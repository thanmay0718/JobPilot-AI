package com.placementpilot.backend.notification.email;

import com.placementpilot.backend.notification.email.EmailTemplateRenderer.RenderedEmail;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

/**
 * Renders the professional white-background HTML and plain-text email verification
 * message. Uses a URL fragment ({@code #token=...}) so raw verification tokens are
 * never sent in HTTP query strings, server access logs, or Referer headers.
 */
@Component
public class VerificationEmailTemplateRenderer {

    public record VerificationEmailPayload(
            String firstName,
            String verificationUrl
    ) {
    }

    public RenderedEmail render(
            VerificationEmailPayload payload,
            String recipientEmail,
            String senderAddress,
            String senderName
    ) {
        String subject = "Verify your email address — JobPilot AI";
        String name = safeName(payload.firstName());
        String safeUrl = EmailTemplateRenderer.sanitizeHttpUrl(payload.verificationUrl());
        if (safeUrl == null) {
            throw new IllegalArgumentException("Verification URL must use http:// or https://");
        }

        String plain = """
                JobPilot AI

                Verify your email address

                Hello %s,

                Please confirm your email address to receive personalized job recommendations and account security notifications.

                Verify my email:
                %s

                This verification link expires in 24 hours.

                If you did not request this email, you can safely ignore it.

                JobPilot AI
                Automated account notification
                """.formatted(name, safeUrl);

        String html = """
                <!doctype html>
                <html lang="en">
                <head>
                  <meta charset="utf-8">
                  <meta name="viewport" content="width=device-width,initial-scale=1">
                  <title>%s</title>
                </head>
                <body style="margin:0;padding:0;background:#f5f7f9;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Arial,Helvetica,sans-serif;color:#17212b;line-height:1.55">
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
                              <h1 style="margin:0 0 14px;font-size:22px;line-height:1.25;font-weight:600;color:#111827">Verify your email address</h1>
                              <p style="margin:0 0 12px;font-size:15px;color:#334155">Hello %s,</p>
                              <p style="margin:0 0 24px;font-size:15px;color:#334155">Please confirm your email address to receive personalized job recommendations and account security notifications.</p>
                              <p style="margin:0 0 24px">
                                <a href="%s" style="display:inline-block;background:#0a66c2;color:#ffffff;text-decoration:none;font-weight:600;font-size:15px;padding:12px 24px;border-radius:8px">Verify my email</a>
                              </p>
                              <p style="margin:0 0 10px;font-size:13px;color:#64748b">This verification link expires in 24 hours.</p>
                              <p style="margin:0;font-size:13px;color:#64748b">If you did not request this email, you can safely ignore it.</p>
                              <p style="margin:26px 0 0;padding-top:16px;border-top:1px solid #edf2f7;font-size:12px;color:#64748b">JobPilot AI · Automated account notification</p>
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
                EmailTemplateRenderer.escapeHtml(name),
                EmailTemplateRenderer.escapeHtml(safeUrl)
        );

        return new RenderedEmail(subject, html, plain, buildRawMime(recipientEmail, senderAddress, senderName, subject, plain, html));
    }

    private static String safeName(String firstName) {
        String clean = EmailTemplateRenderer.sanitizeHeader(firstName);
        if (clean.isEmpty()) return "there";
        return clean.length() > 75 ? clean.substring(0, 75) : clean;
    }

    private static String buildRawMime(
            String to, String fromAddress, String fromName, String subject, String plainText, String html
    ) {
        String safeTo = EmailTemplateRenderer.sanitizeHeader(to);
        String safeFromAddr = EmailTemplateRenderer.sanitizeHeader(fromAddress);
        String safeFromName = EmailTemplateRenderer.sanitizeHeader(fromName == null || fromName.isBlank() ? "JobPilot AI" : fromName).replace("\"", "'");
        String boundary = "jpai-verif-" + UUID.randomUUID();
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
