-- ==============================================================================
-- V15: Job Discovery Source Registry & Company Integration Enhancements
-- Adds normalized name, discovery priority, provenance, careers verification,
-- ATS detection confidence/evidence, and source health tracking fields.
-- ==============================================================================

-- 1. companies enhancements
ALTER TABLE companies ADD COLUMN normalized_name VARCHAR(200);
ALTER TABLE companies ADD COLUMN discovery_priority INTEGER NOT NULL DEFAULT 100;
ALTER TABLE companies ADD COLUMN source_provenance VARCHAR(100);
ALTER TABLE companies ADD COLUMN manual_override BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE companies ADD COLUMN careers_verification_status VARCHAR(40) NOT NULL DEFAULT 'NOT_CHECKED';
ALTER TABLE companies ADD COLUMN careers_last_checked_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE companies ADD COLUMN careers_check_notes VARCHAR(500);

UPDATE companies SET normalized_name = LOWER(TRIM(name)) WHERE normalized_name IS NULL;

ALTER TABLE companies ADD CONSTRAINT chk_companies_careers_verification_status CHECK (
    careers_verification_status IN (
        'VERIFIED', 'REDIRECTED', 'UNAVAILABLE', 'BLOCKED', 'REQUIRES_MANUAL_REVIEW', 'NOT_CHECKED'
    )
);

CREATE INDEX idx_companies_normalized_name ON companies (normalized_name);

-- 2. company_sources enhancements
ALTER TABLE company_sources DROP CONSTRAINT chk_company_sources_ats;
ALTER TABLE company_sources ADD CONSTRAINT chk_company_sources_ats CHECK (
    ats_platform IN (
        'GREENHOUSE', 'LEVER', 'WORKDAY', 'ASHBY', 'SMARTRECRUITERS',
        'ICIMS', 'WORKABLE', 'TALEO', 'CUSTOM', 'UNKNOWN'
    )
);

ALTER TABLE company_sources ADD COLUMN verification_status VARCHAR(40) NOT NULL DEFAULT 'NOT_CHECKED';
ALTER TABLE company_sources ADD COLUMN health_status VARCHAR(30) NOT NULL DEFAULT 'UNKNOWN';
ALTER TABLE company_sources ADD COLUMN ats_confidence VARCHAR(20);
ALTER TABLE company_sources ADD COLUMN ats_confidence_score SMALLINT;
ALTER TABLE company_sources ADD COLUMN ats_evidence TEXT;
ALTER TABLE company_sources ADD COLUMN last_checked_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE company_sources ADD COLUMN last_success_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE company_sources ADD COLUMN last_failure_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE company_sources ADD COLUMN failure_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE company_sources ADD COLUMN consecutive_failure_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE company_sources ADD COLUMN last_http_status INTEGER;
ALTER TABLE company_sources ADD COLUMN last_error_category VARCHAR(60);
ALTER TABLE company_sources ADD COLUMN last_response_duration_ms BIGINT;
ALTER TABLE company_sources ADD COLUMN source_priority INTEGER NOT NULL DEFAULT 100;
ALTER TABLE company_sources ADD COLUMN source_provenance VARCHAR(100);

ALTER TABLE company_sources ADD CONSTRAINT chk_company_sources_verification_status CHECK (
    verification_status IN (
        'VERIFIED', 'REDIRECTED', 'UNAVAILABLE', 'BLOCKED', 'REQUIRES_MANUAL_REVIEW', 'NOT_CHECKED'
    )
);
ALTER TABLE company_sources ADD CONSTRAINT chk_company_sources_health_status CHECK (
    health_status IN ('HEALTHY', 'DEGRADED', 'FAILING', 'DISABLED', 'UNKNOWN')
);
ALTER TABLE company_sources ADD CONSTRAINT chk_company_sources_ats_confidence CHECK (
    ats_confidence IS NULL OR ats_confidence IN ('HIGH', 'MEDIUM', 'LOW')
);

CREATE INDEX idx_company_sources_health ON company_sources (health_status, is_active);

-- 3. job_sources enhancements
ALTER TABLE job_sources ADD COLUMN company_source_id UUID;
ALTER TABLE job_sources ADD COLUMN ats_platform VARCHAR(40) NOT NULL DEFAULT 'UNKNOWN';
ALTER TABLE job_sources ADD COLUMN source_type VARCHAR(30) NOT NULL DEFAULT 'UNKNOWN';
ALTER TABLE job_sources ADD COLUMN discovery_priority INTEGER NOT NULL DEFAULT 100;
ALTER TABLE job_sources ADD COLUMN rate_limit_per_minute INTEGER NOT NULL DEFAULT 30;
ALTER TABLE job_sources ADD COLUMN concurrency_limit INTEGER NOT NULL DEFAULT 1;
ALTER TABLE job_sources ADD COLUMN backoff_seconds INTEGER NOT NULL DEFAULT 60;
ALTER TABLE job_sources ADD COLUMN health_status VARCHAR(30) NOT NULL DEFAULT 'UNKNOWN';
ALTER TABLE job_sources ADD COLUMN last_attempted_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE job_sources ADD COLUMN last_success_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE job_sources ADD COLUMN last_failure_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE job_sources ADD COLUMN failure_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE job_sources ADD COLUMN consecutive_failure_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE job_sources ADD COLUMN last_http_status INTEGER;
ALTER TABLE job_sources ADD COLUMN last_error VARCHAR(500);
ALTER TABLE job_sources ADD COLUMN last_response_duration_ms BIGINT;
ALTER TABLE job_sources ADD COLUMN source_metadata TEXT;

ALTER TABLE job_sources ADD CONSTRAINT fk_job_sources_company_source
    FOREIGN KEY (company_source_id) REFERENCES company_sources (id) ON DELETE SET NULL;
ALTER TABLE job_sources ADD CONSTRAINT chk_job_sources_ats_platform CHECK (
    ats_platform IN (
        'GREENHOUSE', 'LEVER', 'WORKDAY', 'ASHBY', 'SMARTRECRUITERS',
        'ICIMS', 'WORKABLE', 'TALEO', 'CUSTOM', 'UNKNOWN'
    )
);
ALTER TABLE job_sources ADD CONSTRAINT chk_job_sources_source_type CHECK (
    source_type IN ('ATS_API', 'ATS_BOARD', 'CAREER_PAGE', 'AGGREGATOR', 'UNKNOWN')
);
ALTER TABLE job_sources ADD CONSTRAINT chk_job_sources_health_status CHECK (
    health_status IN ('HEALTHY', 'DEGRADED', 'FAILING', 'DISABLED', 'UNKNOWN')
);

CREATE INDEX idx_job_sources_health_active ON job_sources (health_status, is_active);
CREATE INDEX idx_job_sources_company_source ON job_sources (company_source_id);
