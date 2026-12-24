package com.placementpilot.backend.profile.dto;

import com.placementpilot.backend.profile.entity.ResumeParseStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * DTOs for structured resume parsing and AI-service contract.
 */
public final class ResumeParseDtos {

    private ResumeParseDtos() {
    }

    public record ParsedSkillDto(
            String name,
            String normalizedName,
            String confidence,
            String status
    ) {
    }

    public record ParsedEducationDto(
            String institution,
            String degree,
            String fieldOfStudy,
            String startDate,
            String endDate,
            Boolean isCurrent,
            String gradeText,
            String confidence,
            List<String> missingFields
    ) {
    }

    public record ParsedExperienceDto(
            String company,
            String title,
            String employmentType,
            String location,
            String startDate,
            String endDate,
            Boolean isCurrent,
            Integer durationMonths,
            String descriptionSummary,
            String confidence,
            List<String> missingFields
    ) {
    }

    public record ParsedProjectDto(
            String title,
            String summary,
            List<String> techStack,
            String startDate,
            String endDate,
            String confidence,
            List<String> missingFields
    ) {
    }

    public record ParsedResumeDataDto(
            List<ParsedSkillDto> skills,
            List<ParsedEducationDto> educations,
            List<ParsedExperienceDto> experiences,
            Integer totalExperienceMonths,
            String experienceDurationStatus,
            List<ParsedProjectDto> projects
    ) {
    }

    public record AiParseSuccessPayload(
            String parserVersion,
            String detectedFormat,
            String overallConfidence,
            List<String> warnings,
            ParsedResumeDataDto parsedData
    ) {
    }

    public record AiParseErrorPayload(
            String errorCode,
            String message,
            String detectedFormat
    ) {
    }

    public record ResumeParseResponse(
            UUID resumeId,
            ResumeParseStatus parseStatus,
            Instant parsedAt,
            String parserVersion,
            String detectedFormat,
            String overallConfidence,
            List<String> warnings,
            String errorCode,
            String errorSummary,
            ParsedResumeDataDto parsedData
    ) {
    }
}
