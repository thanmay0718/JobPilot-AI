package com.placementpilot.backend.application;

import com.placementpilot.backend.application.service.ApplicationLifecyclePolicy;
import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.model.ApplicationStatus;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApplicationLifecyclePolicyTest {

    private final ApplicationLifecyclePolicy policy = new ApplicationLifecyclePolicy();

    @Test
    void allowsStandardHumanInTheLoopProgression() {
        assertThatCode(() -> {
            policy.validateTransition(ApplicationStatus.PENDING_APPROVAL, ApplicationStatus.APPROVED, false, null);
            policy.validateTransition(ApplicationStatus.APPROVED, ApplicationStatus.SUBMITTED, false, null);
            policy.validateTransition(ApplicationStatus.SUBMITTED, ApplicationStatus.UNDER_REVIEW, false, null);
            policy.validateTransition(ApplicationStatus.UNDER_REVIEW, ApplicationStatus.SHORTLISTED, false, null);
            policy.validateTransition(ApplicationStatus.SHORTLISTED, ApplicationStatus.ASSESSMENT, false, null);
            policy.validateTransition(ApplicationStatus.ASSESSMENT, ApplicationStatus.INTERVIEW, false, null);
            policy.validateTransition(ApplicationStatus.INTERVIEW, ApplicationStatus.OFFER, false, null);
            policy.validateTransition(ApplicationStatus.OFFER, ApplicationStatus.OFFER_ACCEPTED, false, null);
        }).doesNotThrowAnyException();
    }

    @Test
    void allowsRealisticSkippedStages() {
        assertThat(policy.canTransition(ApplicationStatus.SUBMITTED, ApplicationStatus.SHORTLISTED, false)).isTrue();
        assertThat(policy.canTransition(ApplicationStatus.SUBMITTED, ApplicationStatus.INTERVIEW, false)).isTrue();
        assertThat(policy.canTransition(ApplicationStatus.SUBMITTED, ApplicationStatus.OFFER, false)).isTrue();
        assertThat(policy.canTransition(ApplicationStatus.SHORTLISTED, ApplicationStatus.OFFER, false)).isTrue();
        assertThat(policy.canTransition(ApplicationStatus.PENDING_APPROVAL, ApplicationStatus.SUBMITTED, false)).isTrue();
    }

    @Test
    void rejectsInvalidTransitionsWithoutCorrection() {
        assertThatThrownBy(() -> policy.validateTransition(
                ApplicationStatus.PENDING_APPROVAL, ApplicationStatus.OFFER, false, null))
                .isInstanceOf(BusinessValidationException.class);

        assertThatThrownBy(() -> policy.validateTransition(
                ApplicationStatus.REJECTED, ApplicationStatus.INTERVIEW, false, null))
                .isInstanceOf(BusinessValidationException.class);

        assertThatThrownBy(() -> policy.validateTransition(
                ApplicationStatus.WITHDRAWN, ApplicationStatus.SUBMITTED, false, null))
                .isInstanceOf(BusinessValidationException.class);

        assertThatThrownBy(() -> policy.validateTransition(
                ApplicationStatus.OFFER_DECLINED, ApplicationStatus.OFFER_ACCEPTED, false, null))
                .isInstanceOf(BusinessValidationException.class);
    }

    @Test
    void requiresAuditCommentForExplicitCorrection() {
        assertThatThrownBy(() -> policy.validateTransition(
                ApplicationStatus.REJECTED, ApplicationStatus.INTERVIEW, true, null))
                .isInstanceOf(BusinessValidationException.class);

        assertThatThrownBy(() -> policy.validateTransition(
                ApplicationStatus.REJECTED, ApplicationStatus.INTERVIEW, true, "   "))
                .isInstanceOf(BusinessValidationException.class);

        assertThatCode(() -> policy.validateTransition(
                ApplicationStatus.REJECTED, ApplicationStatus.INTERVIEW, true, "Recruiter reopened requisition"))
                .doesNotThrowAnyException();
    }

    @Test
    void allowsIdempotentSameStatusAndRejectsNulls() {
        assertThat(policy.canTransition(ApplicationStatus.SUBMITTED, ApplicationStatus.SUBMITTED, false)).isTrue();
        assertThat(policy.canTransition(null, ApplicationStatus.SUBMITTED, false)).isFalse();
        assertThat(policy.canTransition(ApplicationStatus.SUBMITTED, null, false)).isFalse();
    }
}
