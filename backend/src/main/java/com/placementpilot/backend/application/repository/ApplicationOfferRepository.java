package com.placementpilot.backend.application.repository;

import com.placementpilot.backend.application.entity.ApplicationOffer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ApplicationOfferRepository extends JpaRepository<ApplicationOffer, UUID> {

    Optional<ApplicationOffer> findByApplicationId(UUID applicationId);

    List<ApplicationOffer> findByApplicationUserIdOrderByReceivedDateDescUpdatedAtDesc(UUID userId);
}
