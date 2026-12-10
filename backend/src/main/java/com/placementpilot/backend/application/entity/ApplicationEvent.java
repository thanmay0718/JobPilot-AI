package com.placementpilot.backend.application.entity;

import com.placementpilot.backend.common.entity.BaseCreatedEntity;
import com.placementpilot.backend.common.model.ApplicationStatus;
import com.placementpilot.backend.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Immutable audit trail event for an application status transition.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "application_events")
public class ApplicationEvent extends BaseCreatedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 30)
    private ApplicationStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 30)
    private ApplicationStatus toStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "actor_type", nullable = false, length = 20)
    private ApplicationActorType actorType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_user_id")
    private User actorUser;

    @Column(name = "comment", columnDefinition = "TEXT")
    private String comment;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Override
    @PrePersist
    protected void onPrePersist() {
        super.onPrePersist();
        if (this.occurredAt == null) {
            this.occurredAt = getCreatedAt();
        }
    }
}
