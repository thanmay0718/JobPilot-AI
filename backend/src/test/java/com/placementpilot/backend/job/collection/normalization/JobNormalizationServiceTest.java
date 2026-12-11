package com.placementpilot.backend.job.collection.normalization;

import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.job.collection.ingestion.RawJobPayload;
import com.placementpilot.backend.job.entity.JobEmploymentType;
import com.placementpilot.backend.job.entity.WorkMode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JobNormalizationServiceTest {

    private final JobNormalizationService normalizationService = new JobNormalizationService();

    @Test
    void normalizesTitlePreservingSeniorityAndMeaning() {
        Company company = company("IN");
        RawJobPayload payload = new RawJobPayload(
                "ext-1",
                "   Senior   Java   Backend   Developer  ",
                "<p>Build microservices</p>",
                null,
                List.of("Bengaluru, India"),
                "ONSITE",
                "FULL_TIME",
                "Engineering",
                null,
                "https://example.com/jobs/1",
                null,
                null,
                "{}"
        );

        NormalizedJob normalized = normalizationService.normalize(payload, company);

        assertThat(normalized.title()).isEqualTo("Senior Java Backend Developer");
        assertThat(normalized.normalizedTitle()).isEqualTo("senior java backend developer");
        assertThat(normalized.employmentType()).isEqualTo(JobEmploymentType.FULL_TIME);
        assertThat(normalized.workMode()).isEqualTo(WorkMode.ONSITE);
        assertThat(normalized.publishedAt()).isNull();
    }

    @Test
    void mapsEmploymentTypesAndSanitizesUnsafeHtml() {
        Company company = company("IN");
        RawJobPayload payload = new RawJobPayload(
                "ext-2",
                "Software Engineering Intern",
                "<p>Hello</p><script>alert('xss')</script><a href=\"javascript:evil()\" onclick=\"hack()\">Apply</a>",
                null,
                List.of("Remote - US", "San Francisco, CA"),
                "REMOTE",
                "PART_TIME",
                "Engineering",
                null,
                "https://example.com/jobs/2",
                null,
                null,
                "{}"
        );

        NormalizedJob normalized = normalizationService.normalize(payload, company);

        assertThat(normalized.employmentType()).isEqualTo(JobEmploymentType.PART_TIME);
        assertThat(normalized.workMode()).isEqualTo(WorkMode.REMOTE);
        assertThat(normalized.description()).doesNotContain("<script>");
        assertThat(normalized.description()).doesNotContain("javascript:");
        assertThat(normalized.description()).doesNotContain("onclick");
        assertThat(normalized.locations()).hasSize(2);
    }

    private static Company company(String countryCode) {
        Company c = new Company();
        c.setName("Acme Corp");
        c.setCountryCode(countryCode);
        return c;
    }
}
