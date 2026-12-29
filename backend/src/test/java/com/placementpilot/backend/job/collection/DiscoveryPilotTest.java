package com.placementpilot.backend.job.collection;

import com.placementpilot.backend.job.collection.lifecycle.JobLifecycleService;
import com.placementpilot.backend.job.collection.deduplication.JobFingerprintService;
import com.placementpilot.backend.job.collection.normalization.*;
import com.placementpilot.backend.job.collection.scheduler.*;
import com.placementpilot.backend.job.entity.*;
import com.placementpilot.backend.job.repository.*;
import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.company.entity.AtsPlatform;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.io.support.ResourcePropertySource;

import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DiscoveryPilotTest {
    private static final String SIX = "GREENHOUSE_GROWW,GREENHOUSE_GLEANWORK,ASHBY_AIPRISE,ASHBY_COMMURE,ASHBY_HEADOUT,ASHBY_SARVAM";

    private StandardEnvironment env(String codes) throws Exception {
        var env = new StandardEnvironment();
        var sources = env.getPropertySources();
        sources.remove("systemProperties");
        sources.remove("systemEnvironment");
        sources.addFirst(new SystemEnvironmentPropertySource("systemEnvironment", Map.of(
                "DISCOVERY_ONLY", "true", "DISCOVERY_SCHEDULER_ENABLED", "true",
                "DISCOVERY_STALE_RUN_RECOVERY_ENABLED", "false",
                "APP_DISCOVERY_COLLECTION_RESTRICT_TO_ALLOWED_SOURCES", "true",
                "APP_DISCOVERY_COLLECTION_ALLOWED_SOURCE_CODES", codes)));
        sources.addLast(new ResourcePropertySource("classpath:application.properties"));
        return env;
    }

    private JobCollectionProperties bind(StandardEnvironment env) {
        return Binder.get(env).bind("app.discovery.collection", JobCollectionProperties.class).get();
    }

    @Test
    void bindsLauncherVariablesAndRejectsInvalidSets() throws Exception {
        var pilot = bind(env(SIX));
        assertTrue(pilot.isDiscoveryOnly());
        assertTrue(pilot.isSchedulerEnabled());
        assertTrue(pilot.isRestrictToAllowedSources());
        assertEquals(Set.of(SIX.split(",")), pilot.getAllowedSourceCodes());
        for (String code : SIX.split(",")) assertTrue(pilot.allows(code));
        assertFalse(pilot.allows("OTHER"));
        assertTrue(pilot.matchesPilotTenant("ASHBY_COMMURE", AtsPlatform.ASHBY, "Commure"));
        assertFalse(pilot.matchesPilotTenant("ASHBY_COMMURE", AtsPlatform.ASHBY, "other"));
        assertFalse(pilot.matchesPilotTenant("ASHBY_COMMURE", AtsPlatform.GREENHOUSE, "Commure"));
        for (String bad : List.of("", "GREENHOUSE_GROWW", SIX + ",OTHER", SIX.replace("ASHBY_AIPRISE","BAD"))) {
            var environment = env(bad);
            var settings = bind(environment);
            assertFalse(settings.allows("GREENHOUSE_GROWW"));
            assertThrows(IllegalStateException.class, () ->
                    new JobDiscoveryScheduler(null, null, settings, environment));
        }
    }

    @Test
    void singleCycleAndIsolation() throws Exception {
        var environment = env(SIX);
        var settings = bind(environment);
        var orchestrator = mock(JobCollectionOrchestrator.class);
        var lifecycle = mock(JobLifecycleService.class);
        var scheduler = new JobDiscoveryScheduler(orchestrator, lifecycle, settings, environment);
        scheduler.scheduledExpirationSweep();
        verifyNoInteractions(lifecycle);
        scheduler.scheduledCollection();
        scheduler.scheduledCollection();
        scheduler.scheduledExpirationSweep();
        verify(orchestrator).runScheduledCycle(any());
        verify(lifecycle).expireStaleJobs(any());
        environment.getPropertySources().addFirst(new SystemEnvironmentPropertySource(
                "override", Map.of("GMAIL_JOB_ALERTS_ENABLED", "true")));
        assertThrows(IllegalStateException.class, () ->
                new JobDiscoveryScheduler(orchestrator, lifecycle, settings, environment));
    }

    private JobSourceRecord record(String code) {
        var source = new JobSource();
        source.setSourceCode(code);
        var record = new JobSourceRecord();
        record.setJobSource(source);
        return record;
    }

    @Test
    void onlyOwnedDeadlinesCanExpire() throws Exception {
        var jobs = mock(JobRepository.class);
        var records = mock(JobSourceRecordRepository.class);
        var service = new JobLifecycleService(jobs, records, bind(env(SIX)));
        var now = Instant.parse("2026-12-28T00:00:00Z");
        var job = new Job();
        job.setLastSeenAt(now.minusSeconds(360000));
        when(jobs.findByStatusAndApplicationDeadlineBefore(JobStatus.ACTIVE, now)).thenReturn(List.of(job));
        var allowed = record("ASHBY_HEADOUT");
        when(records.findByJobId(job.getId())).thenReturn(List.of(allowed));
        assertEquals(0, service.expireStaleJobs(now));
        job.setApplicationDeadline(now.minusSeconds(1));
        when(records.findByJobId(job.getId())).thenReturn(List.of(allowed, record("OTHER")));
        assertEquals(0, service.expireStaleJobs(now));
        when(records.findByJobId(job.getId())).thenReturn(List.of());
        assertEquals(0, service.expireStaleJobs(now));
        when(records.findByJobId(job.getId())).thenReturn(List.of(allowed));
        assertEquals(1, service.expireStaleJobs(now));
        assertEquals(JobStatus.EXPIRED, job.getStatus());
        verify(jobs, never()).findByStatusAndLastSeenAtBefore(any(), any());
    }

    @Test
    void greenhouseJobIdSurvivesTrackingCleanup() {
        var urls = new JobFingerprintService();
        String base = "https://example.com/careers?gh_jid=";
        assertEquals(urls.canonicalizeUrl(base + "1"),
                urls.canonicalizeUrl(base + "1&gh_src=mail&utm_source=jobs"));
        assertNotEquals(urls.canonicalizeUrl(base + "1"), urls.canonicalizeUrl(base + "2"));
    }

    @Test
    void titleRangesAndLocationsRequireEvidence() {
        assertNotEquals(RoleCategory.JAVA_BACKEND_DEVELOPER, RoleCategoryClassifier.classify("JavaScript Backend"));
        assertEquals(RoleCategory.JAVA_BACKEND_DEVELOPER, RoleCategoryClassifier.classify("Java Backend"));
        assertNotEquals(RoleCategory.SOFTWARE_ENGINEERING_INTERN, RoleCategoryClassifier.classify("International Sales"));
        assertEquals(1, JobNormalizationService.experienceRange("0–1 years of experience").orElseThrow().max().intValueExact());
        assertEquals(2, JobNormalizationService.experienceRange("Experience: 0-2 years").orElseThrow().max().intValueExact());
        for (String text : List.of("Senior Engineer", "0-2 years old", "experience: 6–2 yrs",
                "0–1 years of experience or 2-4 years of experience")) {
            assertTrue(JobNormalizationService.experienceRange(text).isEmpty());
        }
        assertEquals("Bengaluru", LocationNormalizer.canonicalCity("Bangalore"));
        assertEquals("Gurugram", LocationNormalizer.canonicalCity("Gurgaon"));
        assertEquals("Visakhapatnam", LocationNormalizer.canonicalCity("Vizag"));
    }
}
