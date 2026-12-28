package com.placementpilot.backend.notification.email;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.company.entity.*;
import com.placementpilot.backend.job.entity.*;
import com.placementpilot.backend.matching.config.AutoMatchingProperties;
import com.placementpilot.backend.matching.entity.*;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPayload;
import com.placementpilot.backend.notification.entity.*;
import com.placementpilot.backend.notification.repository.*;
import com.placementpilot.backend.notification.service.NotificationEligibilityService;
import com.placementpilot.backend.notification.service.QuietHoursEvaluator;
import com.placementpilot.backend.skill.repository.JobPreferenceRepository;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.*;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

/** No Boot application, external datasource binding, scheduler or production queue. */
class GmailQueueSmokeTest {
    @TestConfiguration(proxyBeanMethods = false)
    @EnableJpaRepositories(basePackageClasses = {NotificationRepository.class, JobPreferenceRepository.class})
    static class QueueDatabase {
        @Bean(destroyMethod = "close")
        HikariDataSource dataSource() {
            var db = new HikariDataSource();
            db.setJdbcUrl("jdbc:h2:mem:smoke" + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE");
            db.setMaximumPoolSize(2);
            Flyway.configure().dataSource(db).locations("classpath:db/migration").load().migrate();
            return db;
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(HikariDataSource db) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setPackagesToScan("com.placementpilot.backend");
            factory.setDataSource(db);
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate"));
            return factory;
        }

        @Bean
        JpaTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }
    }

    @Test
    void offlineDryRun(@TempDir Path dir) {
        offline(dir, DeliveryStatus.PENDING);
    }

    @Test
    void refusesAnyExtraQueueRowBeforeConstructingWorker() {
        try (var ctx = new AnnotationConfigApplicationContext(QueueDatabase.class)) {
            var repo = ctx.getBean(NotificationDeliveryLogRepository.class);
            var payload = new NotificationPayload("Test", "Synthetic test", "Test", "REMOTE", "Test",
                    new BigDecimal("91"), "HIGH", List.of(), List.of(), List.of(), null, Instant.now());
            UUID id = seed(ctx.getBean(JpaTransactionManager.class), UUID.randomUUID() + "@example.invalid",
                    payload, new ObjectMapper().findAndRegisterModules());
            var first = onlyRow(repo, id, DeliveryStatus.PENDING, 0);
            var extra = new NotificationDeliveryLog();
            extra.setNotification(first.getNotification());
            extra.setChannel(NotificationChannel.WHATSAPP);
            extra.setIdempotencyKey("unexpected-second-row");
            repo.saveAndFlush(extra);
            assertEquals(2, repo.count());
            assertThrows(AssertionError.class, () -> onlyRow(repo, id, DeliveryStatus.PENDING, 0));
        }
    }

    @Test
    void mockedAcceptance(@TempDir Path dir) {
        offline(dir, DeliveryStatus.SENT);
    }

    @Test
    void mockedAmbiguityIsNotRetried(@TempDir Path dir) {
        offline(dir, DeliveryStatus.UNKNOWN_OUTCOME);
    }

    @Test
    void mockedRateLimitExhaustsSingleAttempt(@TempDir Path dir) {
        offline(dir, DeliveryStatus.DEAD_LETTER);
    }

    private void offline(Path dir, DeliveryStatus expected) {
        var config = new GmailProperties();
        config.setSenderAddress(UUID.randomUUID() + "@example.invalid");
        config.setClientId("mock");
        config.setClientSecret("mock");
        config.setRefreshToken("mock");
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        if (expected != DeliveryStatus.PENDING) {
            server.expect(requestTo(config.getTokenUrl())).andRespond(withSuccess(
                    "{\"access_token\":\"mock\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
            server.expect(requestTo(config.getSendUrl())).andRespond(expected == DeliveryStatus.DEAD_LETTER
                    ? withStatus(HttpStatus.TOO_MANY_REQUESTS)
                    : withSuccess(expected == DeliveryStatus.SENT ? "{\"id\":\"mock\"}" : "{}", MediaType.APPLICATION_JSON));
        }
        Path marker = dir.resolve("attempt");
        exercise(config, builder.build(), marker, expected, "OFFLINE");
        server.verify();
        assertEquals(expected != DeliveryStatus.PENDING, Files.exists(marker));
        if (Files.exists(marker)) {
            assertThrows(IllegalStateException.class, () -> reserve(marker, "second"));
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "jobpilot.queue.smoke", matches = "send-one-to-my-own-inbox")
    void liveSelfSend() {
        if (System.getenv("CI") != null || !"GmailQueueSmokeTest#liveSelfSend".equals(System.getProperty("test"))) {
            fail("Local single-method selection required.");
        }
        String sender = System.getenv("GMAIL_SENDER_ADDRESS");
        requireSelf(sender, System.getenv("GMAIL_SMOKE_RECIPIENT"));
        Path marker = Path.of(System.getProperty("user.home"), ".jobpilot-queue-smoke.attempt");
        if (!Files.notExists(marker)) fail("Prior attempt or inaccessible marker. Reconcile before proceeding.");
        var config = new GmailProperties();
        config.setSenderAddress(sender);
        config.setClientId(System.getenv("GMAIL_CLIENT_ID"));
        config.setClientSecret(System.getenv("GMAIL_CLIENT_SECRET"));
        config.setRefreshToken(System.getenv("GMAIL_REFRESH_TOKEN"));
        config.validateForLiveMode();
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(config.getConnectTimeoutMs());
        factory.setReadTimeout(config.getReadTimeoutMs());
        // No SQL bind parameters, HTTP traces or exception bodies in the live Surefire report.
        // This method is restricted to its own local test invocation.
        var logging = (ch.qos.logback.classic.LoggerContext) org.slf4j.LoggerFactory.getILoggerFactory();
        logging.stop();
        try {
            exercise(config, RestClient.builder().requestFactory(factory).build(), marker, DeliveryStatus.SENT, "LIVE");
        } catch (RuntimeException | AssertionError ignored) {
            fail("Live verification incomplete. Check the attempt marker, Sent and inbox before considering another run.");
        }
    }

    private static void requireSelf(String sender, String recipient) {
        if (sender == null || !sender.equals(recipient) || sender.length() > 254 ||
                !sender.matches("[a-zA-Z0-9_+-]+(?:\\.[a-zA-Z0-9_+-]+)*@[a-zA-Z0-9-]+(?:\\.[a-zA-Z0-9-]+)+")) {
            throw new IllegalArgumentException("One identical plain sender and recipient mailbox required.");
        }
    }

    @Test
    void rejectsMissingDifferentAndInjectedAddresses() {
        String address = UUID.randomUUID() + "@example.invalid";
        requireSelf(address, address);
        assertThrows(IllegalArgumentException.class, () -> requireSelf(null, null));
        assertThrows(IllegalArgumentException.class, () -> requireSelf(address, "other" + address));
        for (String bad : List.of("", address + "," + address, address + "\r\nBcc: " + address)) {
            assertThrows(IllegalArgumentException.class, () -> requireSelf(bad, bad));
        }
    }

    private static void reserve(Path marker, String reference) {
        try {
            Files.writeString(marker, reference, StandardOpenOption.CREATE_NEW, StandardOpenOption.SYNC);
        } catch (IOException ignored) {
            throw new IllegalStateException("Cannot reserve a new one-shot attempt.");
        }
    }

    private void exercise(GmailProperties config, RestClient http, Path marker, DeliveryStatus expected, String mode) {
        try (var ctx = new AnnotationConfigApplicationContext(QueueDatabase.class)) {
            var tx = ctx.getBean(JpaTransactionManager.class);
            var queue = ctx.getBean(NotificationDeliveryLogRepository.class);
            var prefs = ctx.getBean(NotificationPreferenceRepository.class);
            var eligibility = new NotificationEligibilityService(ctx.getBean(NotificationRepository.class),
                    ctx.getBean(JobPreferenceRepository.class), new AutoMatchingProperties());
            var mapper = new ObjectMapper().findAndRegisterModules();
            var renderer = new EmailTemplateRenderer();
            String self = config.getSenderAddress();
            String ref = UUID.randomUUID().toString();
            String title = "[SYNTHETIC TEST] No real vacancy " + ref;
            var payload = new NotificationPayload("Fictional Company", title, "Test", "REMOTE", "Test",
                    new BigDecimal("91"), "HIGH", List.of("Java"), List.of(), List.of(), null, Instant.now());
            assertEquals(0, queue.count());
            UUID id = seed(tx, self, payload, mapper);
            config.setEnabled(true); // Private instance only. No scheduler bean exists.
            config.setJobAlertEmailEnabled(true);
            config.setDryRun(true);
            config.setRecipientAllowlist(List.of(self));
            config.setBatchSize(1);
            config.setMaxPerRun(1);
            config.setMaxRetries(1);
            var client = new GmailApiClient(http, config, new GmailOAuthTokenProvider(http, config)) {
                @Override
                public GmailSendResult sendRawMessage(String raw) {
                    // Last line of defense, including against a different job for the same mailbox.
                    var row = onlyRow(queue, id, DeliveryStatus.PROCESSING, 1);
                    assertNotNull(row.getSubmissionStartedAt());
                    var reference = renderer.render(payload, self, self, config.getSenderName());
                    if (config.isDryRun() || !canonical(raw).equals(canonical(reference.base64UrlRawMime()))) {
                        throw new IllegalStateException("Unapproved submission.");
                    }
                    reserve(marker, ref);
                    return super.sendRawMessage(raw);
                }
            };
            var worker = new EmailDeliveryWorkerService(config, queue, prefs, eligibility,
                    new QuietHoursEvaluator(), renderer, client, mapper, tx);
            onlyRow(queue, id, DeliveryStatus.PENDING, 0);
            var dry = worker.runCycle();
            assertEquals(1, dry.inspected());
            assertEquals(1, dry.prepared());
            assertEquals(0, dry.claimed());
            assertEquals(0, dry.accepted());
            var pending = onlyRow(queue, id, DeliveryStatus.PENDING, 0);
            assertNull(pending.getSubmissionStartedAt());
            assertNull(pending.getProviderMessageId());
            assertTrue(Files.notExists(marker));
            System.out.println(mode + " synthetic reference " + ref + " | dry inspected=1 prepared=1 PENDING attempts=0");
            if (expected == DeliveryStatus.PENDING) return;

            config.setDryRun(false);
            var run = worker.runCycle();
            var state = queue.findById(id).orElseThrow().getDeliveryStatus();
            System.out.println(mode + " synthetic reference " + ref + " | " + state + " accepted=" + run.accepted());
            assertEquals(1, run.claimed());
            var result = onlyRow(queue, id, expected, 1);
            assertNull(result.getNextRetryAt());
            assertTrue(Files.exists(marker));
            if (expected == DeliveryStatus.SENT) {
                assertEquals(1, run.accepted());
                assertNotNull(result.getSentAt());
                assertTrue(result.getProviderMessageId() != null && !result.getProviderMessageId().isBlank());
            } else if (expected == DeliveryStatus.UNKNOWN_OUTCOME) {
                assertEquals(1, run.ambiguousOutcomes());
                assertNull(result.getProviderMessageId());
            } else {
                assertEquals(1, run.deadLettered());
            }
        }
    }

    private static String canonical(String raw) {
        // Renderer generates a fresh random multipart boundary on every render.
        return new String(Base64.getUrlDecoder().decode(raw), UTF_8)
                .replaceAll("jpai-[a-f0-9-]{36}", "jpai-boundary");
    }

    private static NotificationDeliveryLog onlyRow(NotificationDeliveryLogRepository repo, UUID id,
                                                    DeliveryStatus status, int attempts) {
        assertEquals(1, repo.count());
        var row = repo.findById(id).orElseThrow();
        assertEquals(NotificationChannel.EMAIL, row.getChannel());
        assertEquals(status, row.getDeliveryStatus());
        assertEquals(attempts, row.getAttemptCount().intValue());
        assertEquals(1, row.getMaxAttempts().intValue());
        return row;
    }

    private static UUID seed(JpaTransactionManager tx, String self, NotificationPayload payload, ObjectMapper mapper) {
        var em = SharedEntityManagerCreator.createSharedEntityManager(Objects.requireNonNull(tx.getEntityManagerFactory()));
        return new TransactionTemplate(tx).execute(status -> {
            var now = Instant.now();
            var user = new User();
            user.setEmail(self);
            user.setEmailVerified(true);
            user.setEmailVerifiedAt(now);
            user.setAccountStatus(AccountStatus.ACTIVE);
            user.setPasswordHash("disabled");
            em.persist(user);
            var pref = new NotificationPreference();
            pref.setUser(user);
            pref.setInAppEnabled(false);
            pref.setWhatsappEnabled(false);
            pref.setEmailEnabled(true);
            em.persist(pref);

            var company = new Company();
            company.setSlug("synthetic");
            company.setName(payload.companyName());
            company.setNormalizedName("synthetic");
            company.setOfficialWebsite("https://example.invalid");
            company.setNormalizedDomain("example.invalid");
            company.setCareersUrl("https://example.invalid/jobs");
            company.setHeadquartersLocation("Test");
            company.setIndustry(CompanyIndustry.PRODUCT_TECH);
            company.setCompanySizeCategory(CompanySizeCategory.MID_SIZE);
            company.setActive(true);
            em.persist(company);
            var job = new Job();
            job.setCompany(company);
            job.setCanonicalUrl("https://example.invalid/1");
            job.setCanonicalUrlHash("a".repeat(64));
            job.setDedupFingerprint("b".repeat(64));
            job.setTitle(payload.jobTitle());
            job.setNormalizedTitle("synthetic");
            job.setRoleCategory(RoleCategory.JAVA_BACKEND_DEVELOPER);
            job.setWorkMode(WorkMode.REMOTE);
            job.setEmploymentType(JobEmploymentType.FULL_TIME);
            job.setDescription("Synthetic test only");
            job.setStatus(JobStatus.ACTIVE);
            job.setFirstSeenAt(now);
            job.setLastSeenAt(now);
            em.persist(job);
            var version = new MatchingAlgorithmVersion();
            version.setVersionCode("smoke");
            version.setDescription("Test");
            version.setActive(true);
            em.persist(version);
            var match = new JobMatch();
            match.setUser(user);
            match.setJob(job);
            match.setAlgorithmVersion(version);
            match.setMatchScore(payload.matchScore());
            match.setSkillMatchScore(payload.matchScore());
            match.setRoleRelevanceScore(payload.matchScore());
            match.setDataCompletenessScore(new BigDecimal("100"));
            match.setConfidenceLevel("HIGH");
            match.setLocationCompatible(true);
            match.setGraduationEligible(true);
            match.setExperienceCompatible(true);
            match.setLatest(true);
            match.setGeneratedAt(now);
            match.setQualificationStatus(MatchQualificationStatus.QUALIFIED);
            em.persist(match);
            var alert = new Notification();
            alert.setUser(user);
            alert.setJob(job);
            alert.setJobMatch(match);
            alert.setNotificationType(NotificationType.JOB_MATCH_ALERT);
            alert.setTitle(payload.jobTitle());
            alert.setBody("Synthetic test only");
            alert.setInAppVisible(false);
            alert.setIdempotencyKey("smoke");
            alert.setPayloadJson(mapper.valueToTree(payload).toString());
            em.persist(alert);
            var delivery = new NotificationDeliveryLog();
            delivery.setNotification(alert);
            delivery.setChannel(NotificationChannel.EMAIL);
            delivery.setMaxAttempts((short) 1);
            delivery.setIdempotencyKey("smoke-email");
            em.persist(delivery);
            return delivery.getId();
        });
    }
}
