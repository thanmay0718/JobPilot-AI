package com.placementpilot.backend.discovery.verification;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.company.entity.CareersVerificationStatus;
import org.springframework.stereotype.Service;

import javax.net.ssl.SSLException;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.http.HttpTimeoutException;
import java.time.Instant;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Safely verifies candidate careers URLs with SSRF guards, pinned IP connections,
 * redirect loop detection, controlled redirect hops, timeouts, and bounded response size.
 */
@Service
public class CareersUrlVerificationService {

    static final int MAX_REDIRECTS = 5;
    static final int MAX_BODY_BYTES = 512 * 1024;

    private final UrlSafetyValidator urlSafetyValidator;
    private final HttpProbeClient httpProbeClient;

    public CareersUrlVerificationService(
            UrlSafetyValidator urlSafetyValidator,
            HttpProbeClient httpProbeClient
    ) {
        this.urlSafetyValidator = urlSafetyValidator;
        this.httpProbeClient = httpProbeClient;
    }

    public CareersVerificationResult verify(String rawUrl) {
        Instant now = Instant.now();
        UrlSafetyValidator.ValidatedTarget target;
        try {
            target = urlSafetyValidator.validateAndPin(rawUrl);
        } catch (BusinessValidationException ex) {
            return new CareersVerificationResult(
                    CareersVerificationStatus.REQUIRES_MANUAL_REVIEW,
                    rawUrl,
                    null,
                    null,
                    0L,
                    ex.getMessage(),
                    "UNSAFE_OR_INVALID_URL",
                    "",
                    now
            );
        } catch (UrlSafetyValidator.DnsResolutionException ex) {
            return new CareersVerificationResult(
                    CareersVerificationStatus.UNAVAILABLE,
                    rawUrl,
                    null,
                    null,
                    0L,
                    "DNS resolution failed.",
                    "DNS_FAILURE",
                    "",
                    now
            );
        }

        String initialUrl = target.uri().toString();
        Set<String> visitedUrls = new HashSet<>();
        visitedUrls.add(initialUrl);
        long totalDuration = 0L;
        boolean redirected = false;

        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            HttpProbeClient.ProbeResponse response;
            try {
                response = httpProbeClient.get(target.uri(), target.pinnedAddress(), MAX_BODY_BYTES);
            } catch (BusinessValidationException ex) {
                return new CareersVerificationResult(
                        CareersVerificationStatus.REQUIRES_MANUAL_REVIEW,
                        initialUrl,
                        target.uri().toString(),
                        null,
                        totalDuration,
                        ex.getMessage(),
                        "RESPONSE_TOO_LARGE",
                        "",
                        now
                );
            } catch (HttpTimeoutException | SocketTimeoutException ex) {
                return new CareersVerificationResult(
                        CareersVerificationStatus.UNAVAILABLE,
                        initialUrl,
                        target.uri().toString(),
                        null,
                        totalDuration,
                        "Connection or read timed out.",
                        "TIMEOUT",
                        "",
                        now
                );
            } catch (SSLException ex) {
                return new CareersVerificationResult(
                        CareersVerificationStatus.UNAVAILABLE,
                        initialUrl,
                        target.uri().toString(),
                        null,
                        totalDuration,
                        "TLS handshake failed.",
                        "TLS_ERROR",
                        "",
                        now
                );
            } catch (IOException ex) {
                return new CareersVerificationResult(
                        CareersVerificationStatus.UNAVAILABLE,
                        initialUrl,
                        target.uri().toString(),
                        null,
                        totalDuration,
                        "Network error during verification.",
                        "NETWORK_ERROR",
                        "",
                        now
                );
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return new CareersVerificationResult(
                        CareersVerificationStatus.UNAVAILABLE,
                        initialUrl,
                        target.uri().toString(),
                        null,
                        totalDuration,
                        "Verification interrupted.",
                        "INTERRUPTED",
                        "",
                        now
                );
            }

            totalDuration += response.durationMs();
            int status = response.statusCode();

            if (isRedirect(status)) {
                String location = response.locationHeader();
                if (location == null || location.isBlank()) {
                    return new CareersVerificationResult(
                            CareersVerificationStatus.REQUIRES_MANUAL_REVIEW,
                            initialUrl,
                            target.uri().toString(),
                            status,
                            totalDuration,
                            "Redirect response missing Location header.",
                            "INVALID_REDIRECT",
                            "",
                            now
                    );
                }
                if (hop == MAX_REDIRECTS) {
                    return new CareersVerificationResult(
                            CareersVerificationStatus.REQUIRES_MANUAL_REVIEW,
                            initialUrl,
                            target.uri().toString(),
                            status,
                            totalDuration,
                            "Exceeded maximum redirect limit (" + MAX_REDIRECTS + ").",
                            "TOO_MANY_REDIRECTS",
                            "",
                            now
                    );
                }
                URI resolvedTarget = target.uri().resolve(location.trim());
                try {
                    target = urlSafetyValidator.validateAndPin(resolvedTarget.toString());
                    if (!visitedUrls.add(target.uri().toString())) {
                        return new CareersVerificationResult(
                                CareersVerificationStatus.REQUIRES_MANUAL_REVIEW,
                                initialUrl,
                                target.uri().toString(),
                                status,
                                totalDuration,
                                "Redirect loop detected.",
                                "REDIRECT_LOOP",
                                "",
                                now
                        );
                    }
                    redirected = true;
                    continue;
                } catch (BusinessValidationException ex) {
                    return new CareersVerificationResult(
                            CareersVerificationStatus.REQUIRES_MANUAL_REVIEW,
                            initialUrl,
                            resolvedTarget.toString(),
                            status,
                            totalDuration,
                            "Redirect target blocked by SSRF policy: " + ex.getMessage(),
                            "UNSAFE_REDIRECT",
                            "",
                            now
                    );
                } catch (UrlSafetyValidator.DnsResolutionException ex) {
                    return new CareersVerificationResult(
                            CareersVerificationStatus.UNAVAILABLE,
                            initialUrl,
                            resolvedTarget.toString(),
                            status,
                            totalDuration,
                            "Redirect target DNS resolution failed.",
                            "DNS_FAILURE",
                            "",
                            now
                    );
                }
            }

            if (status >= 200 && status < 300) {
                String body = response.bodySnippet() == null ? "" : response.bodySnippet();
                if (looksLikeValidCareersOrAtsResponse(body, response.contentType())) {
                    CareersVerificationStatus finalStatus = redirected
                            ? CareersVerificationStatus.REDIRECTED
                            : CareersVerificationStatus.VERIFIED;
                    return new CareersVerificationResult(
                            finalStatus,
                            initialUrl,
                            target.uri().toString(),
                            status,
                            totalDuration,
                            redirected ? "Verified after redirect." : "Verified HTTP 2xx careers response.",
                            null,
                            truncateSnippet(body),
                            now
                    );
                }
                return new CareersVerificationResult(
                        CareersVerificationStatus.REQUIRES_MANUAL_REVIEW,
                        initialUrl,
                        target.uri().toString(),
                        status,
                        totalDuration,
                        "HTTP 2xx received, but response does not resemble a careers or ATS page.",
                        "LOW_CONFIDENCE_PAGE",
                        truncateSnippet(body),
                        now
                );
            }

            if (status == 401 || status == 403 || status == 429) {
                return new CareersVerificationResult(
                        CareersVerificationStatus.BLOCKED,
                        initialUrl,
                        target.uri().toString(),
                        status,
                        totalDuration,
                        "Access restricted or rate-limited (HTTP " + status + ").",
                        "HTTP_" + status,
                        "",
                        now
                );
            }

            return new CareersVerificationResult(
                    CareersVerificationStatus.UNAVAILABLE,
                    initialUrl,
                    target.uri().toString(),
                    status,
                    totalDuration,
                    "Endpoint returned HTTP " + status + ".",
                    "HTTP_" + status,
                    "",
                    now
            );
        }

        return new CareersVerificationResult(
                CareersVerificationStatus.UNAVAILABLE,
                initialUrl,
                target.uri().toString(),
                null,
                totalDuration,
                "Verification did not complete.",
                "UNKNOWN",
                "",
                now
        );
    }

    private static boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    private static boolean looksLikeValidCareersOrAtsResponse(String body, String contentType) {
        if (body.isBlank()) {
            return false;
        }
        String lower = body.toLowerCase(Locale.ROOT);
        if (contentType != null && contentType.toLowerCase(Locale.ROOT).contains("application/json")) {
            return lower.contains("jobs") || lower.contains("postings") || lower.contains("title");
        }
        return lower.contains("career")
                || lower.contains("jobs")
                || lower.contains("hiring")
                || lower.contains("openings")
                || lower.contains("greenhouse")
                || lower.contains("lever")
                || lower.contains("ashby")
                || lower.contains("workday")
                || lower.contains("smartrecruiters")
                || lower.contains("icims")
                || lower.contains("workable")
                || lower.contains("taleo");
    }

    private static String truncateSnippet(String body) {
        return body.length() <= 2048 ? body : body.substring(0, 2048);
    }
}
