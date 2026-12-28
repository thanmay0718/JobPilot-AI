package com.placementpilot.backend.application.repository;

import com.placementpilot.backend.application.entity.ApplicationInterviewRound;
import com.placementpilot.backend.application.entity.InterviewRoundStatus;
import com.placementpilot.backend.application.entity.InterviewRoundType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ApplicationInterviewRoundRepository extends JpaRepository<ApplicationInterviewRound, UUID> {

    List<ApplicationInterviewRound> findByApplicationIdOrderByRoundNumberAsc(UUID applicationId);

    Optional<ApplicationInterviewRound> findByIdAndApplicationId(UUID id, UUID applicationId);

    List<ApplicationInterviewRound> findByApplicationUserIdOrderByScheduledAtAsc(UUID userId);

    List<ApplicationInterviewRound> findByApplicationUserIdAndStatusInAndScheduledAtGreaterThanEqualOrderByScheduledAtAsc(
            UUID userId,
            Collection<InterviewRoundStatus> statuses,
            Instant from
    );

    long countByApplicationUserIdAndStatusIn(UUID userId, Collection<InterviewRoundStatus> statuses);

    long countByApplicationUserIdAndStatusInAndScheduledAtGreaterThanEqual(
            UUID userId,
            Collection<InterviewRoundStatus> statuses,
            Instant from
    );

    long countByApplicationUserIdAndRoundTypeInAndStatusIn(
            UUID userId,
            Collection<InterviewRoundType> roundTypes,
            Collection<InterviewRoundStatus> statuses
    );
}
