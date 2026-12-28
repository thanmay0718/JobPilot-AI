package com.placementpilot.backend.profile.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.profile.client.AiResumeParserClient;
import com.placementpilot.backend.profile.client.AiResumeParserClient.AiParseResult;
import com.placementpilot.backend.profile.dto.ResumeParseDtos.AiParseSuccessPayload;
import com.placementpilot.backend.profile.dto.ResumeParseDtos.ParsedResumeDataDto;
import com.placementpilot.backend.profile.dto.ResumeParseDtos.ResumeParseResponse;
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.entity.ResumeParseResult;
import com.placementpilot.backend.profile.entity.ResumeParseStatus;
import com.placementpilot.backend.profile.repository.ResumeParseResultRepository;
import com.placementpilot.backend.profile.repository.ResumeRepository;
import com.placementpilot.backend.profile.storage.ResumeStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Orchestrates authenticated, ownership-isolated resume parsing via {@link AiResumeParserClient}.
 * Stores structured parse results separately from candidate-entered profile tables.
 */
@Service
public class ResumeParsingService {

    private static final Logger log = LoggerFactory.getLogger(ResumeParsingService.class);
    private static final String DEFAULT_PARSER_VERSION = "1.0.0";

    private final ResumeRepository resumeRepository;
    private final ResumeParseResultRepository parseResultRepository;
    private final ResumeStorageService storageService;
    private final AiResumeParserClient aiClient;
    private final JobMatchRepository jobMatchRepository;
    private final ObjectMapper objectMapper;
    private final long maxFileSizeBytes;

    @Autowired
    public ResumeParsingService(
            ResumeRepository resumeRepository,
            ResumeParseResultRepository parseResultRepository,
            ResumeStorageService storageService,
            AiResumeParserClient aiClient,
            JobMatchRepository jobMatchRepository,
            ObjectMapper objectMapper,
            @Value("${app.resume.max-file-size-bytes:5242880}") long maxFileSizeBytes
    ) {
        this.resumeRepository = resumeRepository;
        this.parseResultRepository = parseResultRepository;
        this.storageService = storageService;
        this.aiClient = aiClient;
        this.jobMatchRepository = jobMatchRepository;
        this.objectMapper = objectMapper;
        this.maxFileSizeBytes = maxFileSizeBytes;
    }

    public ResumeParsingService(
            ResumeRepository resumeRepository,
            ResumeParseResultRepository parseResultRepository,
            ResumeStorageService storageService,
            AiResumeParserClient aiClient,
            ObjectMapper objectMapper,
            long maxFileSizeBytes
    ) {
        this(resumeRepository, parseResultRepository, storageService, aiClient, null, objectMapper, maxFileSizeBytes);
    }

    @Transactional
    public ResumeParseResponse parseOwnedResume(UUID userId, UUID resumeId) {
        Resume resume = resumeRepository.findByIdAndUserId(resumeId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Resume not found."));

        Instant now = Instant.now();
        String detectedFormat = inferFormat(resume.getContentType());

        if ("DOC".equals(detectedFormat)) {
            return recordFailure(resume, detectedFormat, "UNSUPPORTED_FORMAT_FOR_PARSING",
                    "Legacy binary .doc format is accepted for storage but cannot be parsed; upload PDF or DOCX.", now);
        }

        byte[] bytes;
        try (InputStream in = storageService.load(resume.getStorageKey())) {
            bytes = in.readNBytes((int) Math.min(Integer.MAX_VALUE, maxFileSizeBytes + 1));
        } catch (IOException ex) {
            log.warn("Failed to read stored resume for parsing resumeId={}", resumeId);
            return recordFailure(resume, detectedFormat, "STORAGE_READ_ERROR",
                    "Stored resume binary could not be read for parsing.", now);
        }

        if (bytes.length == 0) {
            return recordFailure(resume, detectedFormat, "EMPTY_DOCUMENT",
                    "Stored resume file is empty.", now);
        }
        if (bytes.length > maxFileSizeBytes) {
            return recordFailure(resume, detectedFormat, "FILE_TOO_LARGE",
                    "Stored resume file exceeds maximum allowed parsing size.", now);
        }

        AiParseResult aiResult = aiClient.parseResume(bytes, sanitizeForwardFilename(detectedFormat), resume.getContentType());
        if (!aiResult.succeeded()) {
            String fmt = aiResult.detectedFormat() != null ? aiResult.detectedFormat() : detectedFormat;
            String userMessage = toUserFriendlyErrorMessage(aiResult.errorCode(), aiResult.errorSummary());
            if (isTransientOrInfraError(aiResult.errorCode())) {
                ResumeParseResult existing = parseResultRepository.findByResumeId(resumeId).orElse(null);
                if (existing != null
                        && existing.getParseStatus() == ResumeParseStatus.PARSED
                        && existing.getParsedPayloadJson() != null) {
                    log.warn("Preserving existing PARSED resume after transient re-parse error resumeId={} errorCode={}",
                            resumeId, aiResult.errorCode());
                    return new ResumeParseResponse(
                            resume.getId(),
                            existing.getParseStatus(),
                            existing.getParsedAt(),
                            existing.getParserVersion(),
                            existing.getDetectedFormat(),
                            existing.getOverallConfidence(),
                            readWarnings(existing.getWarningsJson()),
                            aiResult.errorCode(),
                            userMessage,
                            readJson(existing.getParsedPayloadJson(), ParsedResumeDataDto.class)
                    );
                }
            }
            return recordFailure(resume, fmt, aiResult.errorCode(), truncate(userMessage, 500), now);
        }

        AiParseSuccessPayload payload = aiResult.payload();
        ResumeParseResult entity = parseResultRepository.findByResumeId(resumeId).orElseGet(ResumeParseResult::new);
        entity.setResume(resume);
        entity.setParserVersion(nonBlankOrDefault(payload.parserVersion(), DEFAULT_PARSER_VERSION));
        entity.setParseStatus(ResumeParseStatus.PARSED);
        entity.setDetectedFormat(nonBlankOrDefault(payload.detectedFormat(), detectedFormat));
        entity.setOverallConfidence(payload.overallConfidence());
        entity.setTotalExperienceMonths(payload.parsedData() != null ? payload.parsedData().totalExperienceMonths() : null);
        entity.setExperienceDurationStatus(payload.parsedData() != null && payload.parsedData().experienceDurationStatus() != null
                ? payload.parsedData().experienceDurationStatus() : "UNKNOWN");
        entity.setParsedPayloadJson(writeJson(payload.parsedData()));
        entity.setWarningsJson(writeJson(payload.warnings() != null ? payload.warnings() : List.of()));
        entity.setErrorCode(null);
        entity.setErrorSummary(null);
        entity.setParsedAt(now);

        parseResultRepository.save(entity);
        resume.setParseStatus(ResumeParseStatus.PARSED);
        resume.setParsedAt(now);
        resumeRepository.save(resume);

        if (jobMatchRepository != null) {
            jobMatchRepository.markLatestStaleByUserId(userId);
        }

        log.info("Resume parsed successfully resumeId={} format={} confidence={}",
                resumeId, entity.getDetectedFormat(), entity.getOverallConfidence());
        return toResponse(resume, entity, payload.parsedData(), payload.warnings());
    }

    @Transactional(readOnly = true)
    public ResumeParseResponse getParsedResult(UUID userId, UUID resumeId) {
        Resume resume = resumeRepository.findByIdAndUserId(resumeId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Resume not found."));

        ResumeParseResult entity = parseResultRepository.findByResumeId(resumeId)
                .orElseThrow(() -> new ResourceNotFoundException("Resume has not been parsed yet."));

        ParsedResumeDataDto parsedData = readJson(entity.getParsedPayloadJson(), ParsedResumeDataDto.class);
        List<String> warnings = readWarnings(entity.getWarningsJson());
        return toResponse(resume, entity, parsedData, warnings);
    }

    private ResumeParseResponse recordFailure(
            Resume resume,
            String detectedFormat,
            String errorCode,
            String errorSummary,
            Instant now
    ) {
        ResumeParseResult entity = parseResultRepository.findByResumeId(resume.getId()).orElseGet(ResumeParseResult::new);
        entity.setResume(resume);
        entity.setParserVersion(DEFAULT_PARSER_VERSION);
        entity.setParseStatus(ResumeParseStatus.FAILED);
        entity.setDetectedFormat(nonBlankOrDefault(detectedFormat, "UNKNOWN"));
        entity.setOverallConfidence(null);
        entity.setTotalExperienceMonths(null);
        entity.setExperienceDurationStatus("UNKNOWN");
        entity.setParsedPayloadJson(null);
        entity.setWarningsJson(null);
        entity.setErrorCode(truncate(nonBlankOrDefault(errorCode, "PARSE_FAILED"), 60));
        entity.setErrorSummary(truncate(nonBlankOrDefault(errorSummary, "Resume parsing failed."), 500));
        entity.setParsedAt(now);

        parseResultRepository.save(entity);
        resume.setParseStatus(ResumeParseStatus.FAILED);
        resume.setParsedAt(now);
        resumeRepository.save(resume);

        log.warn("Resume parse failed resumeId={} format={} errorCode={}",
                resume.getId(), entity.getDetectedFormat(), entity.getErrorCode());
        return toResponse(resume, entity, null, List.of());
    }

    private static String inferFormat(String contentType) {
        if ("application/pdf".equalsIgnoreCase(contentType)) {
            return "PDF";
        }
        if ("application/vnd.openxmlformats-officedocument.wordprocessingml.document".equalsIgnoreCase(contentType)) {
            return "DOCX";
        }
        if ("application/msword".equalsIgnoreCase(contentType)) {
            return "DOC";
        }
        return "UNKNOWN";
    }

    private static String sanitizeForwardFilename(String format) {
        return switch (format) {
            case "PDF" -> "resume.pdf";
            case "DOCX" -> "resume.docx";
            default -> "resume.bin";
        };
    }

    private String writeJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize resume parse output.", ex);
        }
    }

    private <T> T readJson(String json, Class<T> type) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to deserialize stored resume parse output.", ex);
        }
    }

    private List<String> readWarnings(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (JsonProcessingException ex) {
            return List.of();
        }
    }

    private static ResumeParseResponse toResponse(
            Resume resume,
            ResumeParseResult entity,
            ParsedResumeDataDto parsedData,
            List<String> warnings
    ) {
        return new ResumeParseResponse(
                resume.getId(),
                entity.getParseStatus(),
                entity.getParsedAt(),
                entity.getParserVersion(),
                entity.getDetectedFormat(),
                entity.getOverallConfidence(),
                warnings != null ? warnings : List.of(),
                entity.getErrorCode(),
                entity.getErrorSummary(),
                parsedData
        );
    }

    private static boolean isTransientOrInfraError(String errorCode) {
        if (errorCode == null) {
            return false;
        }
        return switch (errorCode) {
            case "AI_SERVICE_NOT_CONFIGURED",
                 "AI_SERVICE_INVALID_URL",
                 "AI_SERVICE_UNAVAILABLE",
                 "AI_SERVICE_TIMEOUT",
                 "AI_SERVICE_EMPTY_RESPONSE",
                 "AI_SERVICE_AUTH_MISSING",
                 "AI_SERVICE_HTTP_403",
                 "AI_SERVICE_HTTP_500",
                 "AI_SERVICE_HTTP_502",
                 "AI_SERVICE_HTTP_503",
                 "AI_SERVICE_HTTP_504",
                 "SERVICE_KEY_NOT_CONFIGURED",
                 "MISSING_SERVICE_KEY",
                 "INVALID_SERVICE_KEY" -> true;
            default -> false;
        };
    }

    private static String toUserFriendlyErrorMessage(String errorCode, String fallback) {
        if (errorCode == null) {
            return nonBlankOrDefault(fallback, "Resume processing could not be completed. Please try again.");
        }
        return switch (errorCode) {
            case "AI_SERVICE_NOT_CONFIGURED",
                 "AI_SERVICE_INVALID_URL",
                 "AI_SERVICE_UNAVAILABLE",
                 "AI_SERVICE_TIMEOUT",
                 "AI_SERVICE_EMPTY_RESPONSE",
                 "AI_SERVICE_AUTH_MISSING",
                 "AI_SERVICE_HTTP_403",
                 "SERVICE_KEY_NOT_CONFIGURED",
                 "MISSING_SERVICE_KEY",
                 "INVALID_SERVICE_KEY" ->
                    "Resume processing is temporarily unavailable. Please try again shortly.";
            case "NO_EXTRACTABLE_TEXT", "EMPTY_DOCUMENT" ->
                    "We couldn't extract readable text from this resume. Please upload a text-based PDF or supported DOCX.";
            case "UNSUPPORTED_FORMAT_FOR_PARSING", "UNSUPPORTED_FORMAT" ->
                    "This file format is not supported for automatic parsing. Please upload a text-based PDF or DOCX.";
            case "CORRUPTED_DOCUMENT", "PDF_PARSE_ERROR", "DOCX_PARSE_ERROR" ->
                    "This resume file appears corrupted or unreadable. Please upload a valid PDF or DOCX.";
            case "FILE_TOO_LARGE" ->
                    "This resume exceeds the maximum allowed size for parsing. Please upload a smaller file.";
            default -> nonBlankOrDefault(fallback, "Resume processing could not be completed. Please try again.");
        };
    }

    private static String nonBlankOrDefault(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }

    private static String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}
