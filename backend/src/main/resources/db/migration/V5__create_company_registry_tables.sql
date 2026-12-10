-- ==============================================================================
-- V5: Company Registry
-- Tables: companies, company_sources, company_tags
-- ==============================================================================

CREATE TABLE companies (
    id                    UUID         NOT NULL,
    slug                  VARCHAR(120) NOT NULL,
    name                  VARCHAR(200) NOT NULL,
    official_website      VARCHAR(500) NOT NULL,
    normalized_domain     VARCHAR(255) NOT NULL,
    careers_url           VARCHAR(500) NULL,
    industry              VARCHAR(40)  NOT NULL,
    description           TEXT         NULL,
    country_code          CHAR(2)      NOT NULL DEFAULT 'IN',
    headquarters_location VARCHAR(150) NOT NULL,
    company_size_category VARCHAR(30)  NOT NULL,
    verification_status   VARCHAR(30)  NOT NULL DEFAULT 'PENDING_VERIFICATION',
    last_verified_at      TIMESTAMP WITH TIME ZONE  NULL,
    is_active             BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at            TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_companies PRIMARY KEY (id),
    CONSTRAINT uq_companies_slug UNIQUE (slug),
    CONSTRAINT uq_companies_normalized_domain UNIQUE (normalized_domain),
    CONSTRAINT chk_companies_industry CHECK (
        industry IN (
            'PRODUCT_TECH',
            'IT_SERVICES',
            'STARTUP_SCALEUP',
            'FINTECH',
            'ECOMMERCE_CONSUMER',
            'SAAS_ENTERPRISE',
            'OTHER_TECH'
        )
    ),
    CONSTRAINT chk_companies_size CHECK (
        company_size_category IN ('STARTUP', 'MID_SIZE', 'LARGE', 'ENTERPRISE')
    ),
    CONSTRAINT chk_companies_verification_status CHECK (
        verification_status IN ('VERIFIED', 'PENDING_VERIFICATION', 'REJECTED')
    )
);

CREATE INDEX idx_companies_active_verified ON companies (verification_status, is_active);

CREATE TABLE company_sources (
    id                    UUID          NOT NULL,
    company_id            UUID          NOT NULL,
    ats_platform          VARCHAR(40)   NOT NULL DEFAULT 'UNKNOWN',
    ats_tenant_identifier VARCHAR(200)  NULL,
    job_source_type       VARCHAR(30)   NOT NULL DEFAULT 'UNKNOWN',
    source_url            VARCHAR(1000) NOT NULL,
    is_primary            BOOLEAN       NOT NULL DEFAULT FALSE,
    is_active             BOOLEAN       NOT NULL DEFAULT TRUE,
    last_crawled_at       TIMESTAMP WITH TIME ZONE   NULL,
    last_crawl_status     VARCHAR(30)   NULL,
    created_at            TIMESTAMP WITH TIME ZONE   NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMP WITH TIME ZONE   NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_company_sources PRIMARY KEY (id),
    CONSTRAINT uq_company_sources_company_url UNIQUE (company_id, source_url),
    CONSTRAINT fk_company_sources_company FOREIGN KEY (company_id) REFERENCES companies (id) ON DELETE CASCADE,
    CONSTRAINT chk_company_sources_ats CHECK (
        ats_platform IN (
            'GREENHOUSE', 'LEVER', 'WORKDAY', 'ASHBY', 'SMARTRECRUITERS', 'CUSTOM', 'UNKNOWN'
        )
    ),
    CONSTRAINT chk_company_sources_type CHECK (
        job_source_type IN ('ATS_API', 'ATS_BOARD', 'CAREER_PAGE', 'AGGREGATOR', 'UNKNOWN')
    ),
    CONSTRAINT chk_company_sources_crawl_status CHECK (
        last_crawl_status IS NULL OR last_crawl_status IN ('SUCCESS', 'FAILED', 'RATE_LIMITED', 'NOT_RUN')
    )
);

CREATE INDEX idx_company_sources_company_active ON company_sources (company_id, is_active);

CREATE TABLE company_tags (
    id         UUID         NOT NULL,
    company_id UUID         NOT NULL,
    tag_type   VARCHAR(30)  NOT NULL,
    tag_value  VARCHAR(100) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_company_tags PRIMARY KEY (id),
    CONSTRAINT uq_company_tags_company_type_value UNIQUE (company_id, tag_type, tag_value),
    CONSTRAINT fk_company_tags_company FOREIGN KEY (company_id) REFERENCES companies (id) ON DELETE CASCADE,
    CONSTRAINT chk_company_tags_type CHECK (
        tag_type IN ('SUPPORTED_ROLE', 'SECTOR_TAG', 'HIRING_TIER')
    )
);
