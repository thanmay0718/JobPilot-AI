package com.placementpilot.backend.job.collection.normalization;

import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.job.collection.ingestion.RawJobPayload;
import com.placementpilot.backend.job.entity.JobEmploymentType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class JobClassificationWordBoundaryTest {

    private final JobNormalizationService normalizationService = new JobNormalizationService();

    @Test
    void internalAuditIsNeverMisclassifiedAsInternship() {
        Company c = new Company();
        c.setCountryCode("IN");

        RawJobPayload p1 = new RawJobPayload(
                "1", "Assistant Manager - Internal Audit", "<p>Audit role</p>", null,
                List.of("Bengaluru, India"), null, null, "Finance", null,
                "https://example.com/jobs/1", "https://example.com/jobs/1", null, "{}"
        );
        NormalizedJob n1 = normalizationService.normalize(p1, c);
        assertEquals(JobEmploymentType.UNKNOWN, n1.employmentType());
        assertNotEquals(RoleCategory.SOFTWARE_ENGINEERING_INTERN, n1.roleCategory());

        assertEquals(RoleCategory.SDE_SOFTWARE_ENGINEER, RoleCategoryClassifier.classify("Senior Associate - Internal Audit"));
        assertEquals(RoleCategory.SOFTWARE_ENGINEERING_INTERN, RoleCategoryClassifier.classify("Software Engineering Intern"));
        assertEquals(RoleCategory.SOFTWARE_ENGINEERING_INTERN, RoleCategoryClassifier.classify("Backend Engineering Internship"));

        RawJobPayload p2 = new RawJobPayload(
                "2", "Software Engineer Intern", "<p>Intern role</p>", null,
                List.of("Bengaluru, India"), null, null, "Engineering", null,
                "https://example.com/jobs/2", "https://example.com/jobs/2", null, "{}"
        );
        NormalizedJob n2 = normalizationService.normalize(p2, c);
        assertEquals(JobEmploymentType.INTERNSHIP, n2.employmentType());
    }
}
