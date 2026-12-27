package com.placementpilot.backend.notification.email;

import com.placementpilot.backend.notification.email.EmailTemplateRenderer.RenderedEmail;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;

/**
 * Renders the professional white-background HTML &amp; plain-text successful-login
 * security email. Never includes tokens, passwords, raw user-agent strings, full IP
 * addresses, tracking pixels, or promotional content.
 */
@Component
public class LoginEmailTemplateRenderer {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("h:mm a z", Locale.ENGLISH);

    public record LoginEmailPayload(
            String firstName,
            Instant loginAt,
            String timezone,
            String deviceLabel,
            String browserLabel,
            String securitySettingsUrl
    ) {
    }

    public RenderedEmail render(
            LoginEmailPayload payload,
            String recipientEmail,
            String senderAddress,
            String senderName
    ) {
        String subject = "Successful sign-in to JobPilot AI";
        String preheader = "Your JobPilot AI account was successfully accessed.";
        String greetingName = safeName(payload.firstName());
        ZoneId zone = parseZone(payload.timezone());
        ZonedDateTime zdt = (payload.loginAt() != null ? payload.loginAt() : Instant.now()).atZone(zone);
        String dateText = zdt.format(DATE_FMT);
        String timeText = zdt.format(TIME_FMT);
        String device = EmailTemplateRenderer.sanitizeHeader(payload.deviceLabel());
        String browser = EmailTemplateRenderer.sanitizeHeader(payload.browserLabel());
        String safeUrl = EmailTemplateRenderer.sanitizeHttpUrl(payload.securitySettingsUrl());

        StringBuilder plain = new StringBuilder();
        plain.append("JobPilot AI\n\n");
        plain.append("You've successfully signed in\n\n");
        plain.append("Hello ").append(greetingName).append(",\n\n");
        plain.append("Your JobPilot AI account was successfully accessed.\n\n");
        plain.append("Sign-in details\n");
        plain.append("Date: ").append(dateText).append("\n");
        plain.append("Time: ").append(timeText).append("\n");
        if (!device.isEmpty()) plain.append("Device: ").append(device).append("\n");
        if (!browser.isEmpty()) plain.append("Browser: ").append(browser).append("\n");
        plain.append("\nIf this was you, no further action is required.\n");
        plain.append("If you don't recognize this activity, please secure your account immediately.\n");
        if (safeUrl != null) {
            plain.append("\nManage account security: ").append(safeUrl).append("\n");
        }
        plain.append("\nThis is an automated security notification from JobPilot AI.\n");

        StringBuilder rows = new StringBuilder();
        rows.append(detailRow("Date", dateText));
        rows.append(detailRow("Time", timeText));
        if (!device.isEmpty()) rows.append(detailRow("Device", device));
        if (!browser.isEmpty()) rows.append(detailRow("Browser", browser));

        String cta = safeUrl == null
                ? ""
                : """
                  <p style="margin:24px 0 0"><a href="%s" style="display:inline-block;background:#0a66c2;color:#ffffff;text-decoration:none;font-weight:600;font-size:14px;padding:12px 22px;border-radius:8px">Manage account security</a></p>
                  """.formatted(EmailTemplateRenderer.escapeHtml(safeUrl));

        String html = """
                <!doctype html>
                <html lang="en">
                <head>
                  <meta charset="utf-8">
                  <meta name="viewport" content="width=device-width,initial-scale=1">
                  <title>%s</title>
                </head>
                <body style="margin:0;padding:0;background:#f5f7f9;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Arial,Helvetica,sans-serif;color:#17212b;line-height:1.55">
                  <span style="display:none;max-height:0;overflow:hidden;opacity:0">%s</span>
                  <table role="presentation" width="100%%" cellpadding="0" cellspacing="0">
                    <tr>
                      <td align="center" style="padding:28px 12px">
                        <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="max-width:560px;background:#ffffff;border:1px solid #e2e8f0;border-radius:12px">
                          <tr>
                            <td style="padding:24px 28px 16px;border-bottom:1px solid #edf2f7">
                              <span style="font-size:15px;font-weight:700;color:#0a66c2;letter-spacing:-0.01em">JobPilot AI</span>
                            </td>
                          </tr>
                          <tr>
                            <td style="padding:26px 28px 30px">
                              <h1 style="margin:0 0 14px;font-size:22px;line-height:1.25;font-weight:600;color:#111827">You've successfully signed in</h1>
                              <p style="margin:0 0 10px;font-size:15px;color:#334155">Hello %s,</p>
                              <p style="margin:0 0 22px;font-size:15px;color:#334155">Your JobPilot AI account was successfully accessed.</p>
                              <p style="margin:0 0 10px;font-size:12px;font-weight:600;text-transform:uppercase;letter-spacing:0.06em;color:#64748b">Sign-in details</p>
                              <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="background:#f8fafc;border:1px solid #e2e8f0;border-radius:8px;padding:6px 14px">
                                %s
                              </table>
                              <p style="margin:22px 0 8px;font-size:14px;color:#334155">If this was you, no further action is required.</p>
                              <p style="margin:0;font-size:14px;color:#334155">If you don't recognize this activity, please secure your account immediately.</p>
                              %s
                              <p style="margin:26px 0 0;padding-top:16px;border-top:1px solid #edf2f7;font-size:12px;color:#64748b">This is an automated security notification from JobPilot AI.</p>
                            </td>
                          </tr>
                        </table>
                      </td>
                    </tr>
                  </table>
                </body>
                </html>
                """.formatted(
                EmailTemplateRenderer.escapeHtml(subject),
                EmailTemplateRenderer.escapeHtml(preheader),
                EmailTemplateRenderer.escapeHtml(greetingName),
                rows,
                cta
        );

        String text = plain.toString();
        return new RenderedEmail(subject, html, text, buildRawMime(recipientEmail, senderAddress, senderName, subject, text, html));
    }

    /**
     * Conservatively derives a friendly device/OS label from an untrusted User-Agent header.
     * Never returns the raw User-Agent string.
     */
    public static String deriveDeviceLabel(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) return "Unknown device";
        String ua = userAgent.toLowerCase(Locale.ROOT);
        if (ua.contains("iphone")) return "iPhone";
        if (ua.contains("ipad")) return "iPad";
        if (ua.contains("android")) return "Android device";
        if (ua.contains("windows")) return "Windows PC";
        if (ua.contains("mac os x") || ua.contains("macintosh")) return "Mac";
        if (ua.contains("cros")) return "Chromebook";
        if (ua.contains("linux")) return "Linux computer";
        return "Unknown device";
    }

    /**
     * Conservatively derives a friendly browser label from an untrusted User-Agent header.
     */
    public static String deriveBrowserLabel(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) return "Unknown browser";
        String ua = userAgent.toLowerCase(Locale.ROOT);
        if (ua.contains("edg/")) return "Microsoft Edge";
        if (ua.contains("opr/") || ua.contains("opera")) return "Opera";
        if (ua.contains("chrome/") && !ua.contains("edg/")) return "Google Chrome";
        if (ua.contains("firefox/")) return "Mozilla Firefox";
        if (ua.contains("safari/") && !ua.contains("chrome/")) return "Safari";
        return "Unknown browser";
    }

    private static String detailRow(String label, String value) {
        return """
                <tr>
                  <td style="padding:7px 0;font-size:13px;color:#64748b;width:90px">%s</td>
                  <td style="padding:7px 0;font-size:13px;font-weight:600;color:#0f172a">%s</td>
                </tr>
                """.formatted(EmailTemplateRenderer.escapeHtml(label), EmailTemplateRenderer.escapeHtml(value));
    }

    private static String safeName(String firstName) {
        String clean = EmailTemplateRenderer.sanitizeHeader(firstName);
        if (clean.isEmpty()) return "there";
        return clean.length() > 75 ? clean.substring(0, 75) : clean;
    }

    private static ZoneId parseZone(String timezone) {
        if (timezone == null || timezone.isBlank()) return ZoneId.of("Asia/Kolkata");
        try {
            return ZoneId.of(timezone.trim());
        } catch (Exception ex) {
            return ZoneId.of("Asia/Kolkata");
        }
    }

    private static String buildRawMime(
            String to, String fromAddress, String fromName, String subject, String plainText, String html
    ) {
        String safeTo = EmailTemplateRenderer.sanitizeHeader(to);
        String safeFromAddr = EmailTemplateRenderer.sanitizeHeader(fromAddress);
        String safeFromName = EmailTemplateRenderer.sanitizeHeader(fromName == null || fromName.isBlank() ? "JobPilot AI" : fromName).replace("\"", "'");
        String boundary = "jpai-sec-" + UUID.randomUUID();
        StringBuilder mime = new StringBuilder(plainText.length() + html.length() + 512);
        mime.append("From: \"").append(safeFromName).append("\" <").append(safeFromAddr).append(">\r\n");
        mime.append("To: ").append(safeTo).append("\r\n");
        mime.append("Subject: ").append(EmailTemplateRenderer.encodeHeaderUtf8(subject)).append("\r\n");
        mime.append("MIME-Version: 1.0\r\n");
        mime.append("Content-Type: multipart/alternative; boundary=\"").append(boundary).append("\"\r\n\r\n");
        mime.append("--").append(boundary).append("\r\n");
        mime.append("Content-Type: text/plain; charset=\"UTF-8\"\r\n");
        mime.append("Content-Transfer-Encoding: 8bit\r\n\r\n").append(plainText).append("\r\n\r\n");
        mime.append("--").append(boundary).append("\r\n");
        mime.append("Content-Type: text/html; charset=\"UTF-8\"\r\n");
        mime.append("Content-Transfer-Encoding: 8bit\r\n\r\n").append(html).append("\r\n\r\n");
        mime.append("--").append(boundary).append("--\r\n");
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(mime.toString().getBytes(StandardCharsets.UTF_8));
    }
}
