package com.placementpilot.backend.job.entity;

import com.placementpilot.backend.common.entity.BaseCreatedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Normalized location entry for a canonical job opening (supports multi-city and remote jobs).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "job_locations")
public class JobLocation extends BaseCreatedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id", nullable = false)
    private Job job;

    @Column(name = "city", length = 100)
    private String city;

    @Column(name = "state", length = 100)
    private String state;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "country_code", nullable = false, length = 2, columnDefinition = "CHAR(2)")
    private String countryCode = "IN";

    @Column(name = "is_remote", nullable = false)
    private boolean remote = false;

    @Column(name = "raw_location_text", nullable = false, length = 255)
    private String rawLocationText;
}
