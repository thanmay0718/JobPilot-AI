package com.placementpilot.backend.common.entity;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * Base mapped superclass for mutable entities tracking both UTC creation and update timestamps.
 */
@Getter
@Setter
@MappedSuperclass
public abstract class BaseAuditEntity extends BaseCreatedEntity {

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Override
    @PrePersist
    protected void onPrePersist() {
        super.onPrePersist();
        if (this.updatedAt == null) {
            this.updatedAt = getCreatedAt();
        }
    }

    @PreUpdate
    protected void onPreUpdate() {
        this.updatedAt = Instant.now();
    }
}
