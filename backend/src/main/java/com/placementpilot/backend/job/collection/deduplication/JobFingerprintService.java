package com.placementpilot.backend.job.collection.deduplication;

import com.placementpilot.backend.common.model.RoleCategory;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * Deterministic SHA-256 fingerprint computation for job deduplication.
 * - {@link #dedupFingerprint}: SHA-256 of (company_id, normalized_title, role_category) —
 *   the documented cross-source matching key (ADR-008).
 * - {@link #canonicalUrlHash}: SHA-256 of the canonicalized posting URL (tracking params
 *   stripped, scheme/host lowercased, default ports and trailing slashes removed).
 * - {@link #contentHash}: SHA-256 of the observed title + description, used to detect
 *   provider-side edits between observations.
 */
@Service
public class JobFingerprintService {

    private static final String TRACKING_PARAM_PREFIXES = "utm_";
    private static final List<String> TRACKING_PARAMS = List.of(
            "gh_src", "gh_jid", "ref", "ref_src", "source",
            "fbclid", "gclid", "trk", "trackingid", "icid", "mc_cid", "mc_eid", "li_fat_id"
    );

    public String dedupFingerprint(java.util.UUID companyId, String normalizedTitle, RoleCategory roleCategory) {
        return sha256Hex(companyId + "|" + normalizedTitle + "|" + roleCategory.name());
    }

    public String canonicalUrlHash(String rawUrl) {
        return sha256Hex(canonicalizeUrl(rawUrl));
    }

    public String contentHash(String title, String description) {
        return sha256Hex((title == null ? "" : title.trim()) + "\n" + (description == null ? "" : description));
    }

    /**
     * Canonicalizes a posting URL for identity comparison. Falls back to the trimmed raw
     * URL when it cannot be parsed (still deterministic).
     */
    public String canonicalizeUrl(String rawUrl) {
        if (rawUrl == null) {
            return "";
        }
        String trimmed = rawUrl.trim();
        try {
            URI uri = URI.create(trimmed);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            int port = uri.getPort();
            if (port == 80 && "http".equals(scheme) || port == 443 && "https".equals(scheme)) {
                port = -1;
            }
            String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "" : uri.getRawPath();
            if (path.endsWith("/") && path.length() > 1) {
                path = path.substring(0, path.length() - 1);
            }
            String query = canonicalizeQuery(uri.getRawQuery());
            String authority = port == -1 ? host : host + ":" + port;
            return scheme + "://" + authority + path + (query == null ? "" : "?" + query);
        } catch (IllegalArgumentException ex) {
            return trimmed;
        }
    }

    private String canonicalizeQuery(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return null;
        }
        List<String> kept = new ArrayList<>();
        for (String pair : rawQuery.split("&")) {
            if (pair.isBlank()) {
                continue;
            }
            String name = pair.split("=", 2)[0].toLowerCase(Locale.ROOT);
            if (name.startsWith(TRACKING_PARAM_PREFIXES) || TRACKING_PARAMS.contains(name)) {
                continue;
            }
            kept.add(pair);
        }
        if (kept.isEmpty()) {
            return null;
        }
        kept.sort(String.CASE_INSENSITIVE_ORDER);
        return String.join("&", kept);
    }

    static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}
