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

    /**
     * Renders a responsive, dark-mode friendly Gmail daily digest summarizing up to 5
     * best qualified job matches. Returns empty if {@code items} is empty so no empty
     * digest email is ever dispatched.
     */
    public java.util.Optional<RenderedEmail> renderDigest(
            List<NotificationPayload> items,
            String recipientEmail,
            String senderAddress,
            String senderName,
            String portalBaseUrl
    ) {
        if (items == null || items.isEmpty()) {
            return java.util.Optional.empty();
        }
        List<NotificationPayload> top = items.stream()
                .filter(p -> p != null && sanitizeHttpUrl(p.applicationUrl()) != null)
                .limit(5)
                .toList();
        if (top.isEmpty()) {
            return java.util.Optional.empty();
        }

        String safePortal = sanitizeHttpUrl(portalBaseUrl);
        String subject = sanitizeHeader(top.size() == 1
                ? "JobPilot AI | " + (top.get(0).matchScore() != null
                        ? top.get(0).matchScore().stripTrailingZeros().toPlainString() + "% match — "
                        : "")
                        + safeText(top.get(0).jobTitle(), "Opportunity")
                        + (detail(top.get(0).companyName()).isEmpty() ? "" : " at " + detail(top.get(0).companyName()))
                : "JobPilot AI | Your " + top.size() + " best job matches today");

        StringBuilder plain = new StringBuilder(subject).append("\n\n");
        StringBuilder cardsHtml = new StringBuilder();

        for (NotificationPayload p : top) {
            String title = safeText(p.jobTitle(), "Job opening");
            String company = detail(p.companyName());
            String score = p.matchScore() == null ? "" : p.matchScore().stripTrailingZeros().toPlainString() + "% match";
            String loc = detail(p.location());
            String mode = switch (detail(p.workMode()).toUpperCase(java.util.Locale.ROOT)) {
                case "REMOTE" -> "Remote";
                case "HYBRID" -> "Hybrid";
                case "ONSITE", "ON_SITE" -> "On-site";
                default -> "";
            };
            String exp = detail(p.experienceRequirement());
            String meta = java.util.stream.Stream.of(loc, mode, exp)
                    .filter(s -> !s.isEmpty()).distinct().collect(java.util.stream.Collectors.joining(" · "));
            String url = sanitizeHttpUrl(p.applicationUrl());
            String matched = p.matchedSkills() == null ? "" : p.matchedSkills().stream()
                    .map(EmailTemplateRenderer::detail).filter(s -> !s.isEmpty()).limit(5)
                    .collect(java.util.stream.Collectors.joining(", "));
            String missingReq = p.missingRequiredSkills() == null ? "" : p.missingRequiredSkills().stream()
                    .map(EmailTemplateRenderer::detail).filter(s -> !s.isEmpty()).limit(3)
                    .collect(java.util.stream.Collectors.joining(", "));

            plain.append("- ").append(title);
            if (!company.isEmpty()) plain.append(" at ").append(company);
            if (!score.isEmpty()) plain.append(" (").append(score).append(")");
            plain.append("\n");
            if (!meta.isEmpty()) plain.append("  ").append(meta).append("\n");
            if (!matched.isEmpty()) plain.append("  Matched: ").append(matched).append("\n");
            if (!missingReq.isEmpty()) plain.append("  Missing required: ").append(missingReq).append("\n");
            plain.append("  Apply: ").append(url).append("\n\n");

            cardsHtml.append("""
                    <tr><td style="padding:16px 0;border-top:1px solid #26262a">
                    <table role="presentation" width="100%%" cellpadding="0" cellspacing="0">
                    <tr><td style="vertical-align:top">
                    <div style="font-size:16px;font-weight:600;color:#f5f5f7">%s</div>
                    %s%s
                    </td><td align="right" style="vertical-align:top;white-space:nowrap;padding-left:12px">
                    <span style="display:inline-block;padding:4px 10px;border-radius:999px;background:#102a1d;color:#30d158;font-size:12px;font-weight:600">%s</span>
                    </td></tr></table>
                    %s%s
                    <p style="margin:12px 0 0"><a href="%s" style="display:inline-block;background:#0a84ff;color:#ffffff;text-decoration:none;font-size:13px;font-weight:600;padding:8px 14px;border-radius:8px">Official posting</a></p>
                    </td></tr>
                    """.formatted(
                    escapeHtml(title),
                    company.isEmpty() ? "" : "<div style=\"font-size:13px;color:#a1a1aa;margin-top:2px\">" + escapeHtml(company) + "</div>",
                    meta.isEmpty() ? "" : "<div style=\"font-size:12px;color:#8e8e93;margin-top:4px\">" + escapeHtml(meta) + "</div>",
                    escapeHtml(score.isEmpty() ? "Qualified" : score),
                    matched.isEmpty() ? "" : "<p style=\"margin:8px 0 0;font-size:12px;color:#d4d4d8\"><strong style=\"color:#30d158\">Matched:</strong> " + escapeHtml(matched) + "</p>",
                    missingReq.isEmpty() ? "" : "<p style=\"margin:4px 0 0;font-size:12px;color:#d4d4d8\"><strong style=\"color:#ff9f0a\">Missing required:</strong> " + escapeHtml(missingReq) + "</p>",
                    escapeHtml(url)
            ));
        }

        String footerLinks = "";
        if (safePortal != null) {
            plain.append("Manage preferences: ").append(safePortal).append("/notifications\n");
            footerLinks = """
                    <p style="margin:20px 0 0;padding-top:16px;border-top:1px solid #26262a;font-size:12px;color:#8e8e93">
                    <a href="%s/recommended" style="color:#0a84ff;text-decoration:none">View all recommendations</a>
                    &nbsp;·&nbsp;
                    <a href="%s/notifications" style="color:#a1a1aa;text-decoration:none">Manage notification preferences</a>
                    </p>
                    """.formatted(escapeHtml(safePortal), escapeHtml(safePortal));
        }

        String html = """
                <!doctype html>
                <html lang="en"><head><meta charset="utf-8">
                <meta name="viewport" content="width=device-width,initial-scale=1">
                <meta name="color-scheme" content="dark light">
                <title>%s</title></head>
                <body style="margin:0;background:#000000;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Arial,sans-serif;color:#f5f5f7">
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="background:#000000">
                <tr><td align="center" style="padding:24px 12px">
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="max-width:600px;background:#111113;border:1px solid #26262a;border-radius:14px">
                <tr><td style="padding:24px 24px 12px">
                <div style="font-size:13px;font-weight:600;color:#0a84ff;letter-spacing:0.02em">JobPilot AI</div>
                <h1 style="margin:6px 0 0;font-size:22px;line-height:1.3;color:#f5f5f7">%s</h1>
                <p style="margin:6px 0 0;font-size:14px;color:#a1a1aa">Curated from your qualified personalized recommendations.</p>
                </td></tr>
                <tr><td style="padding:0 24px 24px">
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0">
                %s
                </table>
                %s
                <p style="margin:12px 0 0;font-size:11px;color:#71717a">You are receiving this email because Gmail job alerts are enabled in your JobPilot AI preferences. JobPilot AI never submits applications automatically.</p>
                </td></tr></table></td></tr></table></body></html>
                """.formatted(
                escapeHtml(subject),
                escapeHtml(top.size() == 1 ? "Top opportunity match" : "Your " + top.size() + " best matches today"),
                cardsHtml,
                footerLinks
        );

        String text = plain.toString();
        return java.util.Optional.of(new RenderedEmail(
                subject,
                html,
                text,
                buildRawMime(recipientEmail, senderAddress, senderName, subject, text, html)
        ));
    }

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

    public static String encodeHeaderUtf8(String value) {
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
