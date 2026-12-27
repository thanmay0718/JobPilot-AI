package com.placementpilot.backend.application.entity;

import com.placementpilot.backend.common.entity.BaseAuditEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "application_offers")
public class ApplicationOffer extends BaseAuditEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false, unique = true)
    private Application application;

    @Column(name = "received_date")
    private LocalDate receivedDate;

    @Column(name = "offered_designation", length = 200)
    private String offeredDesignation;

    @Column(name = "employment_type", length = 40)
    private String employmentType;

    @Column(name = "work_location", length = 200)
    private String workLocation;

    @Column(name = "work_mode", length = 20)
    private String workMode;

    @Column(name = "joining_date")
    private LocalDate joiningDate;

    @Column(name = "response_deadline")
    private LocalDate responseDeadline;

    @Column(name = "annual_compensation", precision = 14, scale = 2)
    private BigDecimal annualCompensation;

    @Column(name = "fixed_compensation", precision = 14, scale = 2)
    private BigDecimal fixedCompensation;

    @Column(name = "variable_comp", precision = 14, scale = 2)
    private BigDecimal variableComp;

    @Column(name = "internship_stipend", precision = 14, scale = 2)
    private BigDecimal internshipStipend;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency = "INR";

    @Enumerated(EnumType.STRING)
    @Column(name = "decision", nullable = false, length = 30)
    private OfferDecision decision = OfferDecision.PENDING;

    @Column(name = "decision_date")
    private LocalDate decisionDate;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;
}
