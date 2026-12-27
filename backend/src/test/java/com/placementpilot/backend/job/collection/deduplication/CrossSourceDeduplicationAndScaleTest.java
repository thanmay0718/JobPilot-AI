package com.placementpilot.backend.job.collection.deduplication;

import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.job.entity.JobSourceCategory;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CrossSourceDeduplicationAndScaleTest {

    private final JobFingerprintService fingerprintService = new JobFingerprintService();
    private final SourceAuthorityPolicy authorityPolicy = new SourceAuthorityPolicy();

    @Test
    void stripsAggregatorTrackingParamsWhilePreservingMeaningfulParams() {
        String official = "https://careers.acme.example/apply?jobId=9876";
        String fromLinkedIn = "https://careers.acme.example/apply?jobId=9876&utm_source=linkedin&trk=abc&li_fat_id=xyz";
        String fromIndeed = "https://careers.acme.example/apply?utm_medium=cpc&fbclid=111&gclid=222&jobId=9876";

        String h1 = fingerprintService.canonicalUrlHash(official);
        String h2 = fingerprintService.canonicalUrlHash(fromLinkedIn);
        String h3 = fingerprintService.canonicalUrlHash(fromIndeed);

        assertThat(h1).isEqualTo(h2).isEqualTo(h3);
        assertThat(fingerprintService.canonicalizeUrl(fromLinkedIn))
                .isEqualTo("https://careers.acme.example/apply?jobId=9876");

        // Different meaningful jobId must produce distinct hashes.
        String differentJob = "https://careers.acme.example/apply?jobId=9999";
        assertThat(fingerprintService.canonicalUrlHash(differentJob)).isNotEqualTo(h1);
    }

    @Test
    void enforcesSourceAuthorityPriorityHierarchy() {
        assertThat(authorityPolicy.priorityOf(JobSourceCategory.COMPANY_CAREER_PAGE))
                .isLessThan(authorityPolicy.priorityOf(JobSourceCategory.ATS_PLATFORM));
        assertThat(authorityPolicy.priorityOf(JobSourceCategory.ATS_PLATFORM))
                .isLessThan(authorityPolicy.priorityOf(JobSourceCategory.AGGREGATOR));

        // Official URL must never be overwritten by aggregator URL.
        String chosen1 = authorityPolicy.choosePreferredUrl(
                "https://careers.acme.example/jobs/1", JobSourceCategory.COMPANY_CAREER_PAGE,
                "https://agg.example/redirect/1", JobSourceCategory.AGGREGATOR
        );
        assertThat(chosen1).isEqualTo("https://careers.acme.example/jobs/1");

        // Aggregator URL IS upgraded when official career portal URL arrives later.
        String chosen2 = authorityPolicy.choosePreferredUrl(
                "https://agg.example/redirect/1", JobSourceCategory.AGGREGATOR,
                "https://careers.acme.example/jobs/1", JobSourceCategory.COMPANY_CAREER_PAGE
        );
        assertThat(chosen2).isEqualTo("https://careers.acme.example/jobs/1");

        // Missing candidate URL never wipes existing URL.
        String chosen3 = authorityPolicy.choosePreferredUrl(
                "https://boards.greenhouse.io/acme/jobs/1", JobSourceCategory.ATS_PLATFORM,
                "   ", JobSourceCategory.COMPANY_CAREER_PAGE
        );
        assertThat(chosen3).isEqualTo("https://boards.greenhouse.io/acme/jobs/1");
    }

    @Test
    void measuresFingerprintingAndDedupAcross100_500_1000CompaniesAnd10000Observations() {
        for (int companyCount : new int[]{100, 500, 1000}) {
            int totalObservations = 10_000;
            int uniquePerCompany = Math.max(1, 5_000 / companyCount);
            UUID[] companies = new UUID[companyCount];
            for (int i = 0; i < companyCount; i++) {
                companies[i] = UUID.randomUUID();
            }

            long startNanos = System.nanoTime();
            Set<String> canonicalKeys = new HashSet<>();
            Map<String, Integer> dedupCounts = new HashMap<>();
            int duplicatesDetected = 0;

            for (int i = 0; i < totalObservations; i++) {
                UUID comp = companies[i % companyCount];
                int roleIdx = (i / companyCount) % uniquePerCompany;
                String title = "java backend developer " + roleIdx;
                String fp = fingerprintService.dedupFingerprint(comp, title, RoleCategory.JAVA_BACKEND_DEVELOPER);
                if (!canonicalKeys.add(fp)) {
                    duplicatesDetected++;
                }
                dedupCounts.merge(fp, 1, Integer::sum);
            }

            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            System.out.printf("SCALE_BENCH companies=%d observations=%d canonical=%d duplicates=%d elapsedMs=%d%n",
                    companyCount, totalObservations, canonicalKeys.size(), duplicatesDetected, elapsedMs);
            assertThat(canonicalKeys.size() + duplicatesDetected).isEqualTo(totalObservations);
            assertThat(duplicatesDetected).isGreaterThan(0);
        }
    }
}
