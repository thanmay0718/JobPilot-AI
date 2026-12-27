package com.placementpilot.backend.notification.email;

import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPayload;
import com.placementpilot.backend.notification.email.EmailTemplateRenderer.RenderedEmail;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EmailTemplateRendererTest {

    private final EmailTemplateRenderer renderer = new EmailTemplateRenderer();

    @Test
    void rendersResponsiveHtmlPlainTextAndPreviewFile() throws Exception {
        NotificationPayload payload = new NotificationPayload(
                "Acme Cloud India",
                "Java Backend Developer",
                "Hyderabad",
                "HYBRID",
                "0-2 yrs",
                new BigDecimal("94.50"),
                "HIGH",
                List.of("Java", "Spring Boot", "PostgreSQL", "REST APIs"),
                List.of("Docker"),
                List.of("Kubernetes"),
                "https://example.invalid/jobs/12345",
                Instant.parse("2026-12-27T10:00:00Z")
        );

        RenderedEmail email = renderer.render(payload, "candidate@example.com", "alerts@jobpilot.local", "JobPilot AI");

        assertThat(email.subject()).isEqualTo("Java Backend Developer at Acme Cloud India | 94.5% match");
        assertThat(email.htmlBody()).contains("Acme Cloud India", "Java Backend Developer", "94.5% match",
                "Hyderabad · Hybrid · 0-2 years experience", "Kubernetes").containsOnlyOnce("View job posting");
        assertThat(email.htmlBody()).doesNotContain("<img", "pixel");
        assertThat(email.plainTextBody()).contains("Skills you match\nJava, Spring Boot, PostgreSQL, REST APIs",
                "Required skills not found in your resume\nDocker", "Preferred skills not found in your resume\nKubernetes");
        assertThat(email.base64UrlRawMime()).isNotBlank();

        String decoded = new String(Base64.getUrlDecoder().decode(email.base64UrlRawMime()), StandardCharsets.UTF_8);
        assertThat(decoded).contains("multipart/alternative", "text/plain", "text/html");

        // Write synthetic HTML preview for manual inspection.
        Path preview = Path.of("target", "email-preview.html");
        Files.createDirectories(preview.getParent());
        Files.writeString(preview, email.htmlBody(), StandardCharsets.UTF_8);
    }

    @Test
    void escapesHtmlBlocksUnsafeUrlsAndPreventsHeaderInjection() {
        NotificationPayload malicious = new NotificationPayload(
                "<script>alert(1)</script>\r\nBcc:evil@x.com",
                "Java Dev\r\nInjected: Header",
                "Bengaluru",
                "REMOTE",
                null,
                new BigDecimal("88"),
                "HIGH",
                List.of("Java"),
                List.of(),
                List.of(),
                "javascript:alert(1)",
                null
        );

        RenderedEmail email = renderer.render(malicious, "user@example.com\r\nCc:x@y.com", "sender@jobpilot.local", "JobPilot AI");

        assertThat(email.htmlBody()).doesNotContain("<script>");
        assertThat(email.htmlBody()).contains("&lt;script&gt;");
        assertThat(email.htmlBody()).doesNotContain("javascript:");
        assertThat(email.htmlBody()).doesNotContain("View job posting");
        assertThat(email.subject()).doesNotContain("\r", "\n");
        String decoded = new String(Base64.getUrlDecoder().decode(email.base64UrlRawMime()), StandardCharsets.UTF_8);
        assertThat(decoded).doesNotContain("To: user@example.com\r\nCc:");
    }

    @Test
    void keepsSparseAlertsShortAndDeduplicatesLongLists() {
        var payload = new NotificationPayload(null, "Developer", "Unspecified", "UNKNOWN", "Not specified",
                null, null, List.of("Java", " java ", "", "SQL", "Git", "Linux", "Spring", "Docker", "AWS"),
                List.of(), null, null, null);
        var email = renderer.render(payload, "", "", "JobPilot AI");
        assertThat(email.subject()).isEqualTo("Developer");
        for (String body : List.of(email.htmlBody(), email.plainTextBody())) {
            assertThat(body).contains("Java, SQL, Git, Linux, Spring and 2 more")
                    .doesNotContain("Unspecified", "UNKNOWN", "Not specified", "N/A", "not found", "View job posting");
        }
    }
}
