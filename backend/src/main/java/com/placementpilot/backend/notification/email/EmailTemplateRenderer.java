package com.placementpilot.backend.notification.email;

import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPayload;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * Renders responsive, accessible HTML and plain-text job match emails, and builds
 * RFC 2822 MIME {@code multipart/alternative} payloads with strict HTML escaping,
 * header-injection prevention, and safe URL validation.
 */
@Component
public class EmailTemplateRenderer {

    public RenderedEmail render(NotificationPayload payload, String recipientEmail, String senderAddress, String senderName) {
        String title = safeText(payload.jobTitle(), "Job opening");
        String company = detail(payload.companyName());
        String score = payload.matchScore() == null ? "" : payload.matchScore().stripTrailingZeros().toPlainString() + "% match";
        String subject = sanitizeHeader(title + (company.isEmpty() ? "" : " at " + company)
                + (score.isEmpty() ? "" : " | " + score));
        String location = detail(payload.location());
        String mode = switch (detail(payload.workMode()).toUpperCase(java.util.Locale.ROOT)) {
            case "REMOTE" -> "Remote";
            case "HYBRID" -> "Hybrid";
            case "ONSITE", "ON_SITE" -> "On-site";
            default -> "";
        };
        String experience = detail(payload.experienceRequirement()).replace(" yrs", " years");
        if (!experience.isEmpty()) experience += " experience";
        String details = java.util.stream.Stream.of(location, mode, experience)
                .filter(value -> !value.isEmpty()).distinct().collect(java.util.stream.Collectors.joining(" · "));
        String url = sanitizeHttpUrl(payload.applicationUrl());

        StringBuilder plain = new StringBuilder(subject).append("\n");
        if (!details.isEmpty()) plain.append(details).append("\n");
        StringBuilder sections = new StringBuilder();
        appendSkills(sections, plain, "Skills you match", payload.matchedSkills());
        appendSkills(sections, plain, "Required skills not found in your resume", payload.missingRequiredSkills());
        appendSkills(sections, plain, "Preferred skills not found in your resume", payload.missingPreferredSkills());
        String action = "";
        if (url != null) {
            plain.append("\nView job posting\n").append(url).append("\n");
            action = """
                    <p style="margin:24px 0 0"><a href="%s" style="display:inline-block;background:#075b55;color:#fff;text-decoration:none;font-weight:bold;font-size:15px;padding:13px 23px;border-radius:6px">View job posting</a></p>
                    """.formatted(escapeHtml(url));
        }
        String html = """
                <!doctype html>
                <html lang="en"><head><meta charset="utf-8">
                <meta name="viewport" content="width=device-width,initial-scale=1">
                <title>%s</title></head>
                <body style="margin:0;background:#f4f7f8;font:16px/1.5 Arial,Helvetica,sans-serif;color:#172b3c">
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0"><tr><td align="center" style="padding:20px 10px">
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="max-width:580px;background:#fff;border:1px solid #dae3e6;border-radius:10px">
                <tr><td style="padding:22px 5%% 0">
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="color:#075b55;font-weight:bold">
                <tr><td>JobPilot AI</td><td align="right">%s</td></tr></table>
                </td></tr>
                <tr><td style="padding:20px 5%% 28px;overflow-wrap:anywhere;word-break:break-word">
                <h1 style="font-size:24px;line-height:1.25;margin:0">%s</h1>
                %s%s%s%s
                </td></tr></table></td></tr></table></body></html>
                """.formatted(escapeHtml(subject), escapeHtml(score), escapeHtml(title),
                company.isEmpty() ? "" : "<p style=\"margin:5px 0 0;font-weight:bold\">" + escapeHtml(company) + "</p>",
                details.isEmpty() ? "" : "<p style=\"margin:6px 0 0;font-size:15px;color:#465a6c\">" + escapeHtml(details) + "</p>",
                sections, action);
        String text = plain.toString();
        return new RenderedEmail(subject, html, text, buildRawMime(recipientEmail, senderAddress, senderName, subject, text, html));
    }

    private static String detail(String value) {
        String text = sanitizeHeader(value);
        return switch (text.toLowerCase(java.util.Locale.ROOT)) {
            case "not specified", "unspecified", "unknown", "n/a" -> "";
            default -> text;
        };
    }

    private static void appendSkills(StringBuilder html, StringBuilder plain, String label, List<String> skills) {
        if (skills == null) return;
        var unique = new java.util.LinkedHashMap<String, String>();
        for (String skill : skills) {
            String name = detail(skill);
            if (!name.isEmpty()) unique.putIfAbsent(name.toLowerCase(java.util.Locale.ROOT), name);
        }
        if (unique.isEmpty()) return;
        String summary = String.join(", ", unique.values().stream().limit(5).toList());
        if (unique.size() > 5) summary += " and " + (unique.size() - 5) + " more";
        plain.append("\n").append(label).append("\n").append(summary).append("\n");
        html.append("<h2 style=\"border-top:1px solid #e1e8eb;margin:18px 0 4px;padding-top:14px;font-size:14px;color:#43566a\">")
                .append(label).append("</h2><p style=\"margin:0\">").append(escapeHtml(summary)).append("</p>\n");
    }

    private static String buildRawMime(
            String to, String fromAddress, String fromName, String subject, String plainText, String html
    ) {
        String safeTo = sanitizeHeader(to);
        String safeFromAddr = sanitizeHeader(fromAddress);
        String safeFromName = sanitizeHeader(safeText(fromName, "JobPilot AI")).replace("\"", "'");
        String boundary = "jpai-" + UUID.randomUUID();
        StringBuilder mime = new StringBuilder(plainText.length() + html.length() + 512);
        mime.append("From: \"").append(safeFromName).append("\" <").append(safeFromAddr).append(">\r\n");
        mime.append("To: ").append(safeTo).append("\r\n");
        mime.append("Subject: ").append(encodeHeaderUtf8(subject)).append("\r\n");
        mime.append("MIME-Version: 1.0\r\n");
        mime.append("Content-Type: multipart/alternative; boundary=\"").append(boundary).append("\"\r\n\r\n");

        mime.append("--").append(boundary).append("\r\n");
        mime.append("Content-Type: text/plain; charset=\"UTF-8\"\r\n");
        mime.append("Content-Transfer-Encoding: 8bit\r\n\r\n");
        mime.append(plainText).append("\r\n\r\n");

        mime.append("--").append(boundary).append("\r\n");
        mime.append("Content-Type: text/html; charset=\"UTF-8\"\r\n");
        mime.append("Content-Transfer-Encoding: 8bit\r\n\r\n");
        mime.append(html).append("\r\n\r\n");

        mime.append("--").append(boundary).append("--\r\n");
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(mime.toString().getBytes(StandardCharsets.UTF_8));
    }

    public static String escapeHtml(String input) {
        if (input == null) {
            return "";
        }
        return input
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    public static String sanitizeHeader(String input) {
        if (input == null) {
            return "";
        }
        return input.replaceAll("[\\r\\n]+", " ").trim();
    }

    public static String sanitizeHttpUrl(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        String trimmed = url.trim();
        String lower = trimmed.toLowerCase();
        if (lower.startsWith("https://") || lower.startsWith("http://")) {
            return trimmed;
        }
        return null;
    }

    private static String encodeHeaderUtf8(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) > 127) {
                return "=?UTF-8?B?" + Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8)) + "?=";
            }
        }
        return value;
    }

    private static String safeText(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    public record RenderedEmail(
            String subject,
            String htmlBody,
            String plainTextBody,
            String base64UrlRawMime
    ) {
    }
}
