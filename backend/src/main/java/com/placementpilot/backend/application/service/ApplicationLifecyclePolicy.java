package com.placementpilot.backend.application.service;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.model.ApplicationStatus;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Centralized state transition policy for human-in-the-loop job applications.
 * Prevents accidental or invalid transitions while allowing realistic skipped stages
 * (e.g., direct shortlist, direct interview, direct offer) and explicit corrections.
 */
@Component
public class ApplicationLifecyclePolicy {

    private final Map<ApplicationStatus, Set<ApplicationStatus>> allowed = new EnumMap<>(ApplicationStatus.class);

    public ApplicationLifecyclePolicy() {
        allowed.put(ApplicationStatus.PENDING_APPROVAL, EnumSet.of(
                ApplicationStatus.APPROVED,
                ApplicationStatus.SKIPPED,
                ApplicationStatus.SUBMITTED,
                ApplicationStatus.WITHDRAWN
        ));
        allowed.put(ApplicationStatus.APPROVED, EnumSet.of(
                ApplicationStatus.SUBMITTED,
                ApplicationStatus.SKIPPED,
                ApplicationStatus.WITHDRAWN
        ));
        allowed.put(ApplicationStatus.SKIPPED, EnumSet.of(
                ApplicationStatus.PENDING_APPROVAL,
                ApplicationStatus.APPROVED,
                ApplicationStatus.SUBMITTED
        ));
        allowed.put(ApplicationStatus.SUBMITTED, EnumSet.of(
                ApplicationStatus.UNDER_REVIEW,
                ApplicationStatus.SHORTLISTED,
                ApplicationStatus.ASSESSMENT,
                ApplicationStatus.INTERVIEW,
                ApplicationStatus.OFFER,
                ApplicationStatus.REJECTED,
                ApplicationStatus.WITHDRAWN
        ));
        allowed.put(ApplicationStatus.UNDER_REVIEW, EnumSet.of(
                ApplicationStatus.SHORTLISTED,
                ApplicationStatus.ASSESSMENT,
                ApplicationStatus.INTERVIEW,
                ApplicationStatus.OFFER,
                ApplicationStatus.REJECTED,
                ApplicationStatus.WITHDRAWN
        ));
        allowed.put(ApplicationStatus.SHORTLISTED, EnumSet.of(
                ApplicationStatus.ASSESSMENT,
                ApplicationStatus.INTERVIEW,
                ApplicationStatus.OFFER,
                ApplicationStatus.REJECTED,
                ApplicationStatus.WITHDRAWN
        ));
        allowed.put(ApplicationStatus.ASSESSMENT, EnumSet.of(
                ApplicationStatus.SHORTLISTED,
                ApplicationStatus.INTERVIEW,
                ApplicationStatus.OFFER,
                ApplicationStatus.REJECTED,
                ApplicationStatus.WITHDRAWN
        ));
        allowed.put(ApplicationStatus.INTERVIEW, EnumSet.of(
                ApplicationStatus.ASSESSMENT,
                ApplicationStatus.OFFER,
                ApplicationStatus.REJECTED,
                ApplicationStatus.WITHDRAWN
        ));
        allowed.put(ApplicationStatus.OFFER, EnumSet.of(
                ApplicationStatus.OFFER_ACCEPTED,
                ApplicationStatus.OFFER_DECLINED,
                ApplicationStatus.REJECTED,
                ApplicationStatus.WITHDRAWN
        ));
        allowed.put(ApplicationStatus.OFFER_ACCEPTED, EnumSet.of(ApplicationStatus.WITHDRAWN));
        allowed.put(ApplicationStatus.OFFER_DECLINED, EnumSet.noneOf(ApplicationStatus.class));
        allowed.put(ApplicationStatus.REJECTED, EnumSet.noneOf(ApplicationStatus.class));
        allowed.put(ApplicationStatus.WITHDRAWN, EnumSet.noneOf(ApplicationStatus.class));
    }

    public boolean canTransition(ApplicationStatus from, ApplicationStatus to, boolean correction) {
        if (from == null || to == null) {
            return false;
        }
        if (from == to) {
            return true;
        }
        if (correction) {
            return true;
        }
        return allowed.getOrDefault(from, Set.of()).contains(to);
    }

    public void validateTransition(ApplicationStatus from, ApplicationStatus to, boolean correction, String comment) {
        if (!canTransition(from, to, correction)) {
            throw new BusinessValidationException(
                    "Invalid application status transition from " + from + " to " + to + ".");
        }
        if (correction && from != to && (comment == null || comment.isBlank())) {
            throw new BusinessValidationException(
                    "Explicit status corrections require a non-empty audit comment.");
        }
    }
}
