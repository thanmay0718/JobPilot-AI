package com.placementpilot.backend.application.service;

import com.placementpilot.backend.application.dto.ApplicationDtos.ApplicationEventResponse;
import com.placementpilot.backend.application.dto.ApplicationDtos.ApplicationResponse;
import com.placementpilot.backend.application.dto.ApplicationDtos.CreateApplicationRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.CreateInterviewRoundRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.InterviewRoundResponse;
import com.placementpilot.backend.application.dto.ApplicationDtos.MarkAppliedRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.OfferRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.OfferResponse;
import com.placementpilot.backend.application.dto.ApplicationDtos.RecruiterRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.RecruiterResponse;
import com.placementpilot.backend.application.dto.ApplicationDtos.StatusUpdateRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.UpdateApplicationRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.UpdateInterviewRoundRequest;
import com.placementpilot.backend.application.entity.Application;
import com.placementpilot.backend.application.entity.ApplicationActorType;
import com.placementpilot.backend.application.entity.ApplicationEvent;
import com.placementpilot.backend.application.entity.ApplicationInterviewRound;
import com.placementpilot.backend.application.entity.ApplicationOffer;
import com.placementpilot.backend.application.entity.ApplicationRecruiter;
import com.placementpilot.backend.application.entity.InterviewMode;
import com.placementpilot.backend.application.entity.InterviewRoundStatus;
import com.placementpilot.backend.application.entity.OfferDecision;
import com.placementpilot.backend.application.repository.ApplicationEventRepository;
import com.placementpilot.backend.application.repository.ApplicationInterviewRoundRepository;
import com.placementpilot.backend.application.repository.ApplicationOfferRepository;
import com.placementpilot.backend.application.repository.ApplicationRecruiterRepository;
import com.placementpilot.backend.application.repository.ApplicationRepository;
import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.exception.ResourceConflictException;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.common.model.ApplicationStatus;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobLocation;
import com.placementpilot.backend.job.repository.JobLocationRepository;
import com.placementpilot.backend.job.repository.JobRepository;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchExplanation;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.matching.repository.MatchExplanationRepository;
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.repository.ResumeRepository;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ApplicationTrackingService {

    private static final List<InterviewRoundStatus> UPCOMING_ROUND_STATUSES = List.of(
            InterviewRoundStatus.SCHEDULED,
            InterviewRoundStatus.RESCHEDULED
    );

    private final ApplicationRepository applicationRepository;
    private final ApplicationEventRepository eventRepository;
    private final ApplicationInterviewRoundRepository interviewRoundRepository;
    private final ApplicationRecruiterRepository recruiterRepository;
    private final ApplicationOfferRepository offerRepository;
    private final ApplicationLifecyclePolicy lifecyclePolicy;
    private final JobRepository jobRepository;
    private final JobLocationRepository jobLocationRepository;
    private final JobMatchRepository jobMatchRepository;
    private final MatchExplanationRepository matchExplanationRepository;
    private final ResumeRepository resumeRepository;
    private final UserRepository userRepository;

    public ApplicationTrackingService(
            ApplicationRepository applicationRepository,
            ApplicationEventRepository eventRepository,
            ApplicationInterviewRoundRepository interviewRoundRepository,
            ApplicationRecruiterRepository recruiterRepository,
            ApplicationOfferRepository offerRepository,
            ApplicationLifecyclePolicy lifecyclePolicy,
            JobRepository jobRepository,
            JobLocationRepository jobLocationRepository,
            JobMatchRepository jobMatchRepository,
            MatchExplanationRepository matchExplanationRepository,
            ResumeRepository resumeRepository,
            UserRepository userRepository
    ) {
        this.applicationRepository = applicationRepository;
        this.eventRepository = eventRepository;
        this.interviewRoundRepository = interviewRoundRepository;
        this.recruiterRepository = recruiterRepository;
        this.offerRepository = offerRepository;
        this.lifecyclePolicy = lifecyclePolicy;
        this.jobRepository = jobRepository;
        this.jobLocationRepository = jobLocationRepository;
        this.jobMatchRepository = jobMatchRepository;
        this.matchExplanationRepository = matchExplanationRepository;
        this.resumeRepository = resumeRepository;
        this.userRepository = userRepository;
    }

    private static final List<ApplicationStatus> TERMINAL_STATUSES = List.of(
            ApplicationStatus.OFFER_DECLINED,
            ApplicationStatus.REJECTED,
            ApplicationStatus.WITHDRAWN
    );

    private static final java.util.Map<String, String> SORT_WHITELIST = java.util.Map.of(
            "appliedAt", "appliedAt",
            "updatedAt", "updatedAt",
            "company", "snapshotCompanyName",
            "snapshotCompanyName", "snapshotCompanyName",
            "matchScore", "snapshotMatchScore",
            "snapshotMatchScore", "snapshotMatchScore",
            "jobTitle", "snapshotJobTitle",
            "snapshotJobTitle", "snapshotJobTitle"
    );

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_FILTER_TEXT_LENGTH = 120;

    public record ApplicationFilterCriteria(
            ApplicationStatus status,
            String company,
            String jobTitle,
            String location,
            Instant appliedFrom,
            Instant appliedTo,
            java.math.BigDecimal minMatchScore,
            java.math.BigDecimal maxMatchScore,
            UUID resumeId,
            com.placementpilot.backend.job.entity.JobEmploymentType employmentType,
            com.placementpilot.backend.job.entity.WorkMode workMode,
            Boolean hasUpcomingInterviews,
            Boolean hasPendingFollowUp,
            String q
    ) {
        public ApplicationFilterCriteria(
                ApplicationStatus status,
                String company,
                String jobTitle,
                String location,
                Instant appliedFrom,
                Instant appliedTo,
                java.math.BigDecimal minMatchScore,
                java.math.BigDecimal maxMatchScore,
                UUID resumeId,
                com.placementpilot.backend.job.entity.JobEmploymentType employmentType,
                com.placementpilot.backend.job.entity.WorkMode workMode,
                Boolean hasUpcomingInterviews,
                Boolean hasPendingFollowUp
        ) {
            this(status, company, jobTitle, location, appliedFrom, appliedTo, minMatchScore, maxMatchScore,
                    resumeId, employmentType, workMode, hasUpcomingInterviews, hasPendingFollowUp, null);
        }
    }

    @Transactional
    public ApplicationResponse createApplication(UUID userId, CreateApplicationRequest req) {
        if (applicationRepository.existsByUserIdAndJobId(userId, req.jobId())) {
            throw new ResourceConflictException("An application record already exists for this job.");
        }
        Job job = jobRepository.findById(req.jobId())
                .orElseThrow(() -> new ResourceNotFoundException("Job not found."));
        Resume resume = resolveOwnedResume(userId, req.resumeId());
        JobMatch match = resolveMatchForResume(userId, job.getId(), req.jobMatchId(), resume);

        String url = req.applicationUrl() != null && !req.applicationUrl().isBlank()
                ? validateHttpUrl(req.applicationUrl(), "applicationUrl")
                : validateHttpUrl(job.getCanonicalUrl(), "applicationUrl");

        User user = userRepository.getReferenceById(userId);
        Application app = new Application();
        app.setUser(user);
        app.setJob(job);
        app.setJobMatch(match);
        app.setResume(resume);
        app.setApplicationUrl(url);
        app.setApplicationSource(req.applicationSource() == null || req.applicationSource().isBlank()
                ? "MANUAL" : req.applicationSource().trim().toUpperCase());
        app.setReferenceNumber(req.referenceNumber());
        app.setFollowUpDate(req.followUpDate());
        app.setNotes(req.notes());
        app.setStatus(ApplicationStatus.PENDING_APPROVAL);
        captureSnapshot(app, job, match, resume);

        try {
            app = applicationRepository.saveAndFlush(app);
        } catch (DataIntegrityViolationException ex) {
            throw new ResourceConflictException("An application record already exists for this job.");
        }
        recordEvent(app, null, ApplicationStatus.PENDING_APPROVAL, user, "Application record created.");
        return toResponse(app);
    }

    @Transactional(readOnly = true)
    public Page<ApplicationResponse> listApplications(
            UUID userId,
            ApplicationFilterCriteria filter,
            Pageable pageable
    ) {
        validateTextLength(filter.company(), "company");
        validateTextLength(filter.jobTitle(), "jobTitle");
        validateTextLength(filter.location(), "location");
        validateTextLength(filter.q(), "q");
        if (filter.appliedFrom() != null && filter.appliedTo() != null
                && filter.appliedFrom().isAfter(filter.appliedTo())) {
            throw new BusinessValidationException("appliedFrom must not be after appliedTo.");
        }
        if (filter.minMatchScore() != null && filter.maxMatchScore() != null
                && filter.minMatchScore().compareTo(filter.maxMatchScore()) > 0) {
            throw new BusinessValidationException("minMatchScore must not exceed maxMatchScore.");
        }

        Pageable safePageable = buildSafePageable(pageable);
        Instant now = Instant.now();
        java.time.LocalDate today = java.time.LocalDate.now(ZoneId.of("Asia/Kolkata"));

        Specification<Application> spec = (root, cq, cb) -> {
            List<Predicate> preds = new ArrayList<>();
            preds.add(cb.equal(root.get("user").get("id"), userId));
            if (filter.status() != null) {
                preds.add(cb.equal(root.get("status"), filter.status()));
            }
            if (filter.q() != null && !filter.q().isBlank()) {
                String pattern = "%" + filter.q().trim().toLowerCase() + "%";
                preds.add(cb.or(
                        cb.like(cb.lower(cb.coalesce(root.get("snapshotCompanyName"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("snapshotJobTitle"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("referenceNumber"), "")), pattern)
                ));
            }
            if (filter.company() != null && !filter.company().isBlank()) {
                preds.add(cb.like(cb.lower(root.get("snapshotCompanyName")),
                        "%" + filter.company().trim().toLowerCase() + "%"));
            }
            if (filter.jobTitle() != null && !filter.jobTitle().isBlank()) {
                preds.add(cb.like(cb.lower(root.get("snapshotJobTitle")),
                        "%" + filter.jobTitle().trim().toLowerCase() + "%"));
            }
            if (filter.location() != null && !filter.location().isBlank()) {
                preds.add(cb.like(cb.lower(root.get("snapshotLocation")),
                        "%" + filter.location().trim().toLowerCase() + "%"));
            }
            if (filter.appliedFrom() != null) {
                preds.add(cb.greaterThanOrEqualTo(root.get("appliedAt"), filter.appliedFrom()));
            }
            if (filter.appliedTo() != null) {
                preds.add(cb.lessThanOrEqualTo(root.get("appliedAt"), filter.appliedTo()));
            }
            if (filter.minMatchScore() != null) {
                preds.add(cb.greaterThanOrEqualTo(root.get("snapshotMatchScore"), filter.minMatchScore()));
            }
            if (filter.maxMatchScore() != null) {
                preds.add(cb.lessThanOrEqualTo(root.get("snapshotMatchScore"), filter.maxMatchScore()));
            }
            if (filter.resumeId() != null) {
                preds.add(cb.equal(root.get("resume").get("id"), filter.resumeId()));
            }
            if (filter.employmentType() != null) {
                preds.add(cb.equal(root.get("job").get("employmentType"), filter.employmentType()));
            }
            if (filter.workMode() != null) {
                preds.add(cb.equal(root.get("job").get("workMode"), filter.workMode()));
            }
            if (Boolean.TRUE.equals(filter.hasUpcomingInterviews())) {
                jakarta.persistence.criteria.Subquery<UUID> sq = cq.subquery(UUID.class);
                jakarta.persistence.criteria.Root<ApplicationInterviewRound> ir = sq.from(ApplicationInterviewRound.class);
                sq.select(ir.get("id")).where(
                        cb.equal(ir.get("application").get("id"), root.get("id")),
                        ir.get("status").in(UPCOMING_ROUND_STATUSES),
                        cb.greaterThanOrEqualTo(ir.get("scheduledAt"), now)
                );
                preds.add(cb.exists(sq));
            } else if (Boolean.FALSE.equals(filter.hasUpcomingInterviews())) {
                jakarta.persistence.criteria.Subquery<UUID> sq = cq.subquery(UUID.class);
                jakarta.persistence.criteria.Root<ApplicationInterviewRound> ir = sq.from(ApplicationInterviewRound.class);
                sq.select(ir.get("id")).where(
                        cb.equal(ir.get("application").get("id"), root.get("id")),
                        ir.get("status").in(UPCOMING_ROUND_STATUSES),
                        cb.greaterThanOrEqualTo(ir.get("scheduledAt"), now)
                );
                preds.add(cb.not(cb.exists(sq)));
            }
            if (Boolean.TRUE.equals(filter.hasPendingFollowUp())) {
                preds.add(cb.isNotNull(root.get("followUpDate")));
                preds.add(cb.greaterThanOrEqualTo(root.get("followUpDate"), today));
                preds.add(cb.not(root.get("status").in(TERMINAL_STATUSES)));
            }
            return cb.and(preds.toArray(Predicate[]::new));
        };
        return applicationRepository.findAll(spec, safePageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public ApplicationResponse getApplication(UUID userId, UUID id) {
        return toResponse(requireOwned(userId, id));
    }

    @Transactional
    public ApplicationResponse updateMetadata(UUID userId, UUID id, UpdateApplicationRequest req) {
        Application app = requireOwned(userId, id);
        if (req.resumeId() != null) {
            if (app.getAppliedAt() != null) {
                throw new BusinessValidationException(
                        "Cannot change resume on a submitted application via metadata update. Use an explicit status correction.");
            }
            Resume resume = resolveOwnedResume(userId, req.resumeId());
            JobMatch match = resolveMatchForResume(userId, app.getJob().getId(), null, resume);
            app.setResume(resume);
            app.setJobMatch(match);
            captureSnapshot(app, app.getJob(), match, resume);
        }
        if (req.referenceNumber() != null) app.setReferenceNumber(req.referenceNumber());
        if (req.followUpDate() != null) app.setFollowUpDate(req.followUpDate());
        if (req.notes() != null) app.setNotes(req.notes());
        if (req.rejectionReason() != null) app.setRejectionReason(req.rejectionReason());
        if (req.withdrawalReason() != null) app.setWithdrawalReason(req.withdrawalReason());
        return toResponse(applicationRepository.saveAndFlush(app));
    }

    @Transactional
    public ApplicationResponse approve(UUID userId, UUID id) {
        Application app = requireOwned(userId, id);
        if (app.getStatus() == ApplicationStatus.APPROVED) {
            return toResponse(app);
        }
        lifecyclePolicy.validateTransition(app.getStatus(), ApplicationStatus.APPROVED, false, null);
        ApplicationStatus prev = app.getStatus();
        app.setStatus(ApplicationStatus.APPROVED);
        app.setUserApprovedAt(Instant.now());
        app = applicationRepository.saveAndFlush(app);
        recordEvent(app, prev, ApplicationStatus.APPROVED, userRepository.getReferenceById(userId),
                "Explicitly approved by candidate.");
        return toResponse(app);
    }

    @Transactional
    public ApplicationResponse skip(UUID userId, UUID id) {
        return transitionStatus(userId, id, new StatusUpdateRequest(
                ApplicationStatus.SKIPPED, "Skipped by candidate.", false, null));
    }

    @Transactional
    public ApplicationResponse markApplied(UUID userId, UUID id, MarkAppliedRequest req) {
        Application app = requireOwned(userId, id);
        if (app.getStatus() == ApplicationStatus.SUBMITTED) {
            return toResponse(app);
        }
        lifecyclePolicy.validateTransition(app.getStatus(), ApplicationStatus.SUBMITTED, false, null);
        ApplicationStatus prev = app.getStatus();
        UUID requestedResumeId = req != null ? req.resumeId() : null;
        Instant appliedAt = req != null ? req.appliedAt() : null;
        String referenceNumber = req != null ? req.referenceNumber() : null;
        applySubmissionSnapshotAndMetadata(app, userId, requestedResumeId, appliedAt, referenceNumber);
        app.setStatus(ApplicationStatus.SUBMITTED);
        app = applicationRepository.saveAndFlush(app);
        String comment = req != null && req.comment() != null && !req.comment().isBlank()
                ? req.comment()
                : "Candidate confirmed manual external submission.";
        recordEvent(app, prev, ApplicationStatus.SUBMITTED, userRepository.getReferenceById(userId), comment);
        return toResponse(app);
    }

    @Transactional
    public ApplicationResponse transitionStatus(UUID userId, UUID id, StatusUpdateRequest req) {
        Application app = requireOwned(userId, id);
        ApplicationStatus prev = app.getStatus();
        ApplicationStatus target = req.status();
        if (prev == target && !(req.correction() && req.resumeId() != null)) {
            return toResponse(app);
        }
        lifecyclePolicy.validateTransition(prev, target, req.correction(), req.comment());
        if (target == ApplicationStatus.SUBMITTED && (app.getAppliedAt() == null || req.correction())) {
            applySubmissionSnapshotAndMetadata(app, userId, req.resumeId(), req.appliedAt(), req.referenceNumber());
        } else if (req.correction() && req.resumeId() != null) {
            Resume correctedResume = resolveOwnedResume(userId, req.resumeId());
            JobMatch correctedMatch = resolveMatchForResume(userId, app.getJob().getId(), null, correctedResume);
            app.setResume(correctedResume);
            app.setJobMatch(correctedMatch);
            captureSnapshot(app, app.getJob(), correctedMatch, correctedResume);
        }
        app.setStatus(target);
        if (target == ApplicationStatus.APPROVED && app.getUserApprovedAt() == null) {
            app.setUserApprovedAt(Instant.now());
        }
        if (target == ApplicationStatus.REJECTED && req.reason() != null) {
            app.setRejectionReason(req.reason());
        }
        if (target == ApplicationStatus.WITHDRAWN && req.reason() != null) {
            app.setWithdrawalReason(req.reason());
        }
        app = applicationRepository.saveAndFlush(app);
        String note = req.comment() != null && !req.comment().isBlank()
                ? req.comment()
                : (req.correction() ? "Explicit status correction." : "Status updated to " + target + ".");
        recordEvent(app, prev, target, userRepository.getReferenceById(userId), note);
        return toResponse(app);
    }

    @Transactional(readOnly = true)
    public List<ApplicationEventResponse> getHistory(UUID userId, UUID id) {
        requireOwned(userId, id);
        return eventRepository.findByApplicationIdOrderByOccurredAtAscIdAsc(id).stream()
                .map(e -> new ApplicationEventResponse(
                        e.getId(),
                        e.getApplication().getId(),
                        e.getFromStatus(),
                        e.getToStatus(),
                        e.getActorType().name(),
                        e.getActorUser() != null ? e.getActorUser().getId() : null,
                        e.getComment(),
                        e.getOccurredAt()
                ))
                .toList();
    }

    @Transactional
    public InterviewRoundResponse addInterviewRound(UUID userId, UUID appId, CreateInterviewRoundRequest req) {
        Application app = requireOwned(userId, appId);
        if (req.meetingUrl() != null && !req.meetingUrl().isBlank()) {
            validateHttpUrl(req.meetingUrl(), "meetingUrl");
        }
        String tz = req.timezone() == null || req.timezone().isBlank() ? "Asia/Kolkata" : req.timezone().trim();
        validateTimezone(tz);

        ApplicationInterviewRound round = new ApplicationInterviewRound();
        round.setApplication(app);
        round.setRoundNumber(req.roundNumber());
        round.setRoundType(req.roundType());
        round.setTitle(req.title().trim());
        round.setStatus(InterviewRoundStatus.SCHEDULED);
        round.setMode(req.mode() != null ? req.mode() : InterviewMode.ONLINE);
        round.setScheduledAt(req.scheduledAt());
        round.setTimezone(tz);
        round.setDurationMinutes(req.durationMinutes());
        round.setMeetingUrl(req.meetingUrl());
        round.setLocation(req.location());
        round.setInterviewerName(req.interviewerName());
        round.setPreparationNotes(req.preparationNotes());
        return toInterviewResponse(interviewRoundRepository.saveAndFlush(round));
    }

    @Transactional(readOnly = true)
    public List<InterviewRoundResponse> listInterviewRounds(UUID userId, UUID appId) {
        requireOwned(userId, appId);
        return interviewRoundRepository.findByApplicationIdOrderByRoundNumberAsc(appId).stream()
                .map(this::toInterviewResponse)
                .toList();
    }

    @Transactional
    public InterviewRoundResponse updateInterviewRound(UUID userId, UUID appId, UUID roundId, UpdateInterviewRoundRequest req) {
        requireOwned(userId, appId);
        ApplicationInterviewRound round = interviewRoundRepository.findByIdAndApplicationId(roundId, appId)
                .orElseThrow(() -> new ResourceNotFoundException("Interview round not found."));
        if (req.meetingUrl() != null && !req.meetingUrl().isBlank()) {
            round.setMeetingUrl(validateHttpUrl(req.meetingUrl(), "meetingUrl"));
        }
        if (req.timezone() != null && !req.timezone().isBlank()) {
            validateTimezone(req.timezone().trim());
            round.setTimezone(req.timezone().trim());
        }
        if (req.status() != null) round.setStatus(req.status());
        if (req.mode() != null) round.setMode(req.mode());
        if (req.scheduledAt() != null) round.setScheduledAt(req.scheduledAt());
        if (req.durationMinutes() != null) round.setDurationMinutes(req.durationMinutes());
        if (req.location() != null) round.setLocation(req.location());
        if (req.interviewerName() != null) round.setInterviewerName(req.interviewerName());
        if (req.preparationNotes() != null) round.setPreparationNotes(req.preparationNotes());
        if (req.feedback() != null) round.setFeedback(req.feedback());
        if (req.result() != null) round.setResult(req.result());
        if (req.completedAt() != null) round.setCompletedAt(req.completedAt());
        return toInterviewResponse(interviewRoundRepository.saveAndFlush(round));
    }

    @Transactional(readOnly = true)
    public List<InterviewRoundResponse> listUpcomingInterviews(UUID userId) {
        return interviewRoundRepository
                .findByApplicationUserIdAndStatusInAndScheduledAtGreaterThanEqualOrderByScheduledAtAsc(
                        userId, UPCOMING_ROUND_STATUSES, Instant.now())
                .stream()
                .map(this::toInterviewResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<InterviewRoundResponse> listAllInterviews(UUID userId) {
        return interviewRoundRepository
                .findByApplicationUserIdOrderByScheduledAtAsc(userId)
                .stream()
                .map(this::toInterviewResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RecruiterResponse> listAllRecruiters(UUID userId) {
        return recruiterRepository
                .findByApplicationUserIdOrderByUpdatedAtDesc(userId)
                .stream()
                .map(rec -> new RecruiterResponse(rec.getId(), rec.getApplication().getId(), rec.getName(),
                        rec.getDesignation(), rec.getCompany(), rec.getEmail(), rec.getPhoneNumber(),
                        rec.getProfileUrl(), rec.getLastContactedAt(), rec.getFollowUpDate(), rec.getNotes()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<OfferResponse> listAllOffers(UUID userId) {
        return offerRepository
                .findByApplicationUserIdOrderByReceivedDateDescUpdatedAtDesc(userId)
                .stream()
                .map(offer -> new OfferResponse(offer.getId(), offer.getApplication().getId(),
                        offer.getReceivedDate(), offer.getOfferedDesignation(), offer.getEmploymentType(),
                        offer.getWorkLocation(), offer.getWorkMode(), offer.getJoiningDate(),
                        offer.getResponseDeadline(), offer.getAnnualCompensation(), offer.getFixedCompensation(),
                        offer.getVariableComp(), offer.getInternshipStipend(), offer.getCurrency(),
                        offer.getDecision(), offer.getDecisionDate(), offer.getNotes()))
                .toList();
    }

    @Transactional
    public RecruiterResponse upsertRecruiter(UUID userId, UUID appId, RecruiterRequest req) {
        Application app = requireOwned(userId, appId);
        if (req.profileUrl() != null && !req.profileUrl().isBlank()) {
            validateHttpUrl(req.profileUrl(), "profileUrl");
        }
        ApplicationRecruiter rec = recruiterRepository.findByApplicationId(appId)
                .orElseGet(() -> {
                    ApplicationRecruiter created = new ApplicationRecruiter();
                    created.setApplication(app);
                    return created;
                });
        rec.setName(req.name().trim());
        rec.setDesignation(req.designation());
        rec.setCompany(req.company());
        rec.setEmail(req.email());
        rec.setPhoneNumber(req.phoneNumber());
        rec.setProfileUrl(req.profileUrl());
        rec.setLastContactedAt(req.lastContactedAt());
        rec.setFollowUpDate(req.followUpDate());
        rec.setNotes(req.notes());
        rec = recruiterRepository.saveAndFlush(rec);
        return new RecruiterResponse(rec.getId(), appId, rec.getName(), rec.getDesignation(),
                rec.getCompany(), rec.getEmail(), rec.getPhoneNumber(), rec.getProfileUrl(),
                rec.getLastContactedAt(), rec.getFollowUpDate(), rec.getNotes());
    }

    @Transactional(readOnly = true)
    public RecruiterResponse getRecruiter(UUID userId, UUID appId) {
        requireOwned(userId, appId);
        ApplicationRecruiter rec = recruiterRepository.findByApplicationId(appId)
                .orElseThrow(() -> new ResourceNotFoundException("Recruiter details not found."));
        return new RecruiterResponse(rec.getId(), appId, rec.getName(), rec.getDesignation(),
                rec.getCompany(), rec.getEmail(), rec.getPhoneNumber(), rec.getProfileUrl(),
                rec.getLastContactedAt(), rec.getFollowUpDate(), rec.getNotes());
    }

    @Transactional
    public OfferResponse upsertOffer(UUID userId, UUID appId, OfferRequest req) {
        Application app = requireOwned(userId, appId);
        ApplicationOffer offer = offerRepository.findByApplicationId(appId)
                .orElseGet(() -> {
                    ApplicationOffer created = new ApplicationOffer();
                    created.setApplication(app);
                    return created;
                });
        if (req.receivedDate() != null) offer.setReceivedDate(req.receivedDate());
        if (req.offeredDesignation() != null) offer.setOfferedDesignation(req.offeredDesignation());
        if (req.employmentType() != null) offer.setEmploymentType(req.employmentType());
        if (req.workLocation() != null) offer.setWorkLocation(req.workLocation());
        if (req.workMode() != null) offer.setWorkMode(req.workMode());
        if (req.joiningDate() != null) offer.setJoiningDate(req.joiningDate());
        if (req.responseDeadline() != null) offer.setResponseDeadline(req.responseDeadline());
        if (req.annualCompensation() != null) offer.setAnnualCompensation(req.annualCompensation());
        if (req.fixedCompensation() != null) offer.setFixedCompensation(req.fixedCompensation());
        if (req.variableComp() != null) offer.setVariableComp(req.variableComp());
        if (req.internshipStipend() != null) offer.setInternshipStipend(req.internshipStipend());
        if (req.currency() != null) offer.setCurrency(req.currency().toUpperCase());
        if (req.notes() != null) offer.setNotes(req.notes());
        if (req.decision() != null) {
            offer.setDecision(req.decision());
            offer.setDecisionDate(req.decisionDate() != null ? req.decisionDate() : java.time.LocalDate.now());
            if (req.decision() == OfferDecision.ACCEPTED && app.getStatus() == ApplicationStatus.OFFER) {
                transitionStatus(userId, appId, new StatusUpdateRequest(
                        ApplicationStatus.OFFER_ACCEPTED, "Candidate accepted offer.", false, null));
            } else if (req.decision() == OfferDecision.DECLINED && app.getStatus() == ApplicationStatus.OFFER) {
                transitionStatus(userId, appId, new StatusUpdateRequest(
                        ApplicationStatus.OFFER_DECLINED, "Candidate declined offer.", false, null));
            }
        }
        offer = offerRepository.saveAndFlush(offer);
        return new OfferResponse(offer.getId(), appId, offer.getReceivedDate(), offer.getOfferedDesignation(),
                offer.getEmploymentType(), offer.getWorkLocation(), offer.getWorkMode(), offer.getJoiningDate(),
                offer.getResponseDeadline(), offer.getAnnualCompensation(), offer.getFixedCompensation(),
                offer.getVariableComp(), offer.getInternshipStipend(), offer.getCurrency(),
                offer.getDecision(), offer.getDecisionDate(), offer.getNotes());
    }

    @Transactional(readOnly = true)
    public OfferResponse getOffer(UUID userId, UUID appId) {
        requireOwned(userId, appId);
        ApplicationOffer offer = offerRepository.findByApplicationId(appId)
                .orElseThrow(() -> new ResourceNotFoundException("Offer details not found."));
        return new OfferResponse(offer.getId(), appId, offer.getReceivedDate(), offer.getOfferedDesignation(),
                offer.getEmploymentType(), offer.getWorkLocation(), offer.getWorkMode(), offer.getJoiningDate(),
                offer.getResponseDeadline(), offer.getAnnualCompensation(), offer.getFixedCompensation(),
                offer.getVariableComp(), offer.getInternshipStipend(), offer.getCurrency(),
                offer.getDecision(), offer.getDecisionDate(), offer.getNotes());
    }

    private Application requireOwned(UUID userId, UUID appId) {
        return applicationRepository.findByIdAndUserId(appId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Application not found."));
    }

    private Resume resolveOwnedResume(UUID userId, UUID resumeId) {
        if (resumeId == null) {
            return null;
        }
        return resumeRepository.findByIdAndUserId(resumeId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Resume not found."));
    }

    private void applySubmissionSnapshotAndMetadata(
            Application app,
            UUID userId,
            UUID requestedResumeId,
            Instant appliedAt,
            String referenceNumber
    ) {
        Resume effectiveResume = requestedResumeId != null
                ? resolveOwnedResume(userId, requestedResumeId)
                : app.getResume();
        if (referenceNumber != null) {
            app.setReferenceNumber(referenceNumber);
        }
        // Re-resolve matching evidence strictly for the selected resume version.
        // Never carry over an earlier resume's matching score onto a different resume.
        JobMatch matched = resolveMatchForResume(userId, app.getJob().getId(), null, effectiveResume);
        app.setResume(effectiveResume);
        app.setJobMatch(matched);
        captureSnapshot(app, app.getJob(), matched, effectiveResume);
        app.setAppliedAt(appliedAt != null ? appliedAt : (app.getAppliedAt() != null ? app.getAppliedAt() : Instant.now()));
    }

    private JobMatch resolveMatchForResume(UUID userId, UUID jobId, UUID requestedMatchId, Resume resume) {
        UUID resumeId = resume != null ? resume.getId() : null;
        if (requestedMatchId != null) {
            JobMatch match = jobMatchRepository.findByIdAndUserId(requestedMatchId, userId)
                    .filter(m -> m.getJob().getId().equals(jobId))
                    .orElseThrow(() -> new ResourceNotFoundException("Job match not found for this job."));
            UUID matchResumeId = match.getResume() != null ? match.getResume().getId() : null;
            if (resumeId != null && !resumeId.equals(matchResumeId)) {
                throw new BusinessValidationException(
                        "Selected job match does not correspond to the selected resume version.");
            }
            return match;
        }
        JobMatch latest = jobMatchRepository.findByUserIdAndJobIdAndLatestTrue(userId, jobId).orElse(null);
        if (latest == null) {
            return null;
        }
        UUID matchResumeId = latest.getResume() != null ? latest.getResume().getId() : null;
        if (resumeId != null && matchResumeId != null && !resumeId.equals(matchResumeId)) {
            return null;
        }
        if (resumeId != null && matchResumeId == null) {
            return null;
        }
        return latest;
    }

    private void captureSnapshot(Application app, Job job, JobMatch match, Resume resume) {
        app.setSnapshotJobTitle(job.getTitle());
        app.setSnapshotCompanyName(job.getCompany() != null ? job.getCompany().getName() : null);
        List<JobLocation> locs = jobLocationRepository.findByJobId(job.getId());
        if (!locs.isEmpty()) {
            app.setSnapshotLocation(locs.stream()
                    .map(l -> l.getCity() != null && !l.getCity().isBlank() ? l.getCity() : l.getRawLocationText())
                    .distinct().limit(3).collect(Collectors.joining(", ")));
        } else {
            app.setSnapshotLocation(null);
        }
        if (match != null) {
            app.setSnapshotMatchScore(match.getMatchScore());
            MatchExplanation ex = matchExplanationRepository.findByJobMatchId(match.getId()).orElse(null);
            if (ex != null) {
                app.setSnapshotMatchedSkills(ex.getMatchedSkillsSummary());
                app.setSnapshotMissingSkills(ex.getMissingSkillsSummary());
            } else {
                app.setSnapshotMatchedSkills(null);
                app.setSnapshotMissingSkills(null);
            }
        } else {
            // Explicitly represent unavailable matching evidence as unknown (null).
            app.setSnapshotMatchScore(null);
            app.setSnapshotMatchedSkills(null);
            app.setSnapshotMissingSkills(null);
        }
        app.setSnapshotResumeName(resume != null ? resume.getFileName() : null);
    }

    private static void validateTextLength(String value, String field) {
        if (value != null && value.length() > MAX_FILTER_TEXT_LENGTH) {
            throw new BusinessValidationException(field + " must not exceed " + MAX_FILTER_TEXT_LENGTH + " characters.");
        }
    }

    private static Pageable buildSafePageable(Pageable pageable) {
        int page = Math.max(pageable.getPageNumber(), 0);
        int size = pageable.getPageSize();
        if (size <= 0 || size > MAX_PAGE_SIZE) {
            throw new BusinessValidationException("Page size must be between 1 and " + MAX_PAGE_SIZE + ".");
        }
        List<org.springframework.data.domain.Sort.Order> orders = new ArrayList<>();
        for (org.springframework.data.domain.Sort.Order order : pageable.getSort()) {
            String mapped = SORT_WHITELIST.get(order.getProperty());
            if (mapped == null) {
                throw new BusinessValidationException("Unsupported sort field: " + order.getProperty());
            }
            orders.add(new org.springframework.data.domain.Sort.Order(order.getDirection(), mapped));
        }
        if (orders.isEmpty()) {
            orders.add(org.springframework.data.domain.Sort.Order.desc("updatedAt"));
        }
        // Deterministic tie-breaker to prevent unstable pagination.
        orders.add(org.springframework.data.domain.Sort.Order.asc("id"));
        return org.springframework.data.domain.PageRequest.of(
                page, size, org.springframework.data.domain.Sort.by(orders));
    }

    private void recordEvent(Application app, ApplicationStatus from, ApplicationStatus to, User actor, String comment) {
        ApplicationEvent ev = new ApplicationEvent();
        ev.setApplication(app);
        ev.setFromStatus(from);
        ev.setToStatus(to);
        ev.setActorType(ApplicationActorType.USER);
        ev.setActorUser(actor);
        ev.setComment(comment);
        ev.setOccurredAt(Instant.now());
        eventRepository.save(ev);
    }

    private static String validateHttpUrl(String url, String field) {
        if (url == null || url.isBlank()) {
            throw new BusinessValidationException(field + " is required.");
        }
        String trimmed = url.trim();
        if (!trimmed.startsWith("https://") && !trimmed.startsWith("http://")) {
            throw new BusinessValidationException(field + " must use http:// or https://.");
        }
        return trimmed;
    }

    private static void validateTimezone(String tz) {
        try {
            ZoneId.of(tz);
        } catch (DateTimeException ex) {
            throw new BusinessValidationException("Invalid IANA timezone: " + tz);
        }
    }

    private ApplicationResponse toResponse(Application a) {
        return new ApplicationResponse(
                a.getId(), a.getJob().getId(),
                a.getJobMatch() != null ? a.getJobMatch().getId() : null,
                a.getResume() != null ? a.getResume().getId() : null,
                a.getApplicationUrl(), a.getApplicationSource(), a.getStatus(),
                a.getUserApprovedAt(), a.getAppliedAt(), a.getFollowUpDate(),
                a.getReferenceNumber(), a.getRejectionReason(), a.getWithdrawalReason(),
                a.getNotes(), a.getSnapshotJobTitle(), a.getSnapshotCompanyName(),
                a.getSnapshotLocation(), a.getSnapshotMatchScore(),
                a.getSnapshotMatchedSkills(), a.getSnapshotMissingSkills(),
                a.getSnapshotResumeName(), a.getCreatedAt(), a.getUpdatedAt()
        );
    }

    private InterviewRoundResponse toInterviewResponse(ApplicationInterviewRound r) {
        Application a = r.getApplication();
        return new InterviewRoundResponse(
                r.getId(), a.getId(), a.getSnapshotJobTitle(), a.getSnapshotCompanyName(),
                r.getRoundNumber(), r.getRoundType(), r.getTitle(), r.getStatus(), r.getMode(),
                r.getScheduledAt(), r.getTimezone(), r.getDurationMinutes(), r.getMeetingUrl(),
                r.getLocation(), r.getInterviewerName(), r.getPreparationNotes(),
                r.getFeedback(), r.getResult(), r.getCompletedAt()
        );
    }
}
