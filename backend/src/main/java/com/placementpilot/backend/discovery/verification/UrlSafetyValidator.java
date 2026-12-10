package com.placementpilot.backend.discovery.verification;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;

/**
 * Validates and normalizes external HTTP/HTTPS URLs, resolves DNS, enforces SSRF protections
 * (loopback, private IPv4/IPv6, IPv4-mapped IPv6, CGNAT, cloud metadata), and pins the validated IP.
 */
@Component
public class UrlSafetyValidator {

    @FunctionalInterface
    public interface DnsResolver {
        InetAddress[] resolveAll(String host) throws UnknownHostException;
    }

    public record ValidatedTarget(URI uri, InetAddress pinnedAddress) {
    }

    private final DnsResolver dnsResolver;

    public UrlSafetyValidator() {
        this(InetAddress::getAllByName);
    }

    public UrlSafetyValidator(DnsResolver dnsResolver) {
        this.dnsResolver = dnsResolver;
    }

    public URI validateSyntaxAndScheme(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new BusinessValidationException("URL must not be blank.");
        }
        String trimmed = rawUrl.trim();
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException ex) {
            throw new BusinessValidationException("Invalid URL syntax.");
        }

        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new BusinessValidationException("Only HTTP and HTTPS URLs are permitted.");
        }
        if (uri.getUserInfo() != null) {
            throw new BusinessValidationException("URLs containing embedded credentials are not permitted.");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new BusinessValidationException("URL must contain a valid hostname.");
        }
        if (uri.getPort() != -1 && (uri.getPort() < 1 || uri.getPort() > 65535)) {
            throw new BusinessValidationException("URL contains an invalid port.");
        }
        return normalizeUri(uri);
    }

    public ValidatedTarget validateAndPin(String rawUrl) {
        URI normalized = validateSyntaxAndScheme(rawUrl);
        String host = normalized.getHost().toLowerCase(Locale.ROOT);
        if ("localhost".equals(host) || host.endsWith(".localhost") || host.endsWith(".local") || host.endsWith(".internal")) {
            throw new BusinessValidationException("Local or internal hostnames are not permitted.");
        }

        InetAddress[] addresses;
        try {
            addresses = dnsResolver.resolveAll(host);
        } catch (UnknownHostException ex) {
            throw new DnsResolutionException("Unable to resolve destination host.", ex);
        }

        if (addresses == null || addresses.length == 0) {
            throw new DnsResolutionException("No DNS records found for destination host.", null);
        }

        for (InetAddress address : addresses) {
            if (isDisallowedAddress(address)) {
                throw new BusinessValidationException("Destination resolves to a disallowed private, loopback, or metadata IP.");
            }
        }
        return new ValidatedTarget(normalized, addresses[0]);
    }

    public URI validateForOutboundFetch(String rawUrl) {
        return validateAndPin(rawUrl).uri();
    }

    public String extractNormalizedDomain(String rawUrl) {
        URI uri = validateSyntaxAndScheme(rawUrl);
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (host.startsWith("www.") && host.length() > 4) {
            return host.substring(4);
        }
        return host;
    }

    public String normalizeUrl(String rawUrl) {
        return validateSyntaxAndScheme(rawUrl).toString();
    }

    private static URI normalizeUri(URI uri) {
        try {
            String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            while (host.endsWith(".")) {
                host = host.substring(0, host.length() - 1);
            }
            String path = (uri.getRawPath() == null || uri.getRawPath().isEmpty()) ? "/" : uri.getRawPath();
            return new URI(scheme, null, host, uri.getPort(), path, uri.getRawQuery(), null);
        } catch (URISyntaxException ex) {
            throw new BusinessValidationException("Unable to normalize URL.");
        }
    }

    static boolean isDisallowedAddress(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            return isDisallowedIpv4Bytes(bytes[0] & 0xFF, bytes[1] & 0xFF);
        }
        if (bytes.length == 16) {
            // Check IPv4-mapped IPv6 (::ffff:0:0/96)
            boolean isIpv4Mapped = true;
            for (int i = 0; i < 10; i++) {
                if (bytes[i] != 0) {
                    isIpv4Mapped = false;
                    break;
                }
            }
            if (isIpv4Mapped && (bytes[10] & 0xFF) == 0xFF && (bytes[11] & 0xFF) == 0xFF) {
                return isDisallowedIpv4Bytes(bytes[12] & 0xFF, bytes[13] & 0xFF);
            }

            int b0 = bytes[0] & 0xFF;
            int b1 = bytes[1] & 0xFF;
            // IPv6 Unique Local Address (fc00::/7), Link-Local (fe80::/10), Site-Local (fec0::/10)
            if ((b0 & 0xFE) == 0xFC || (b0 == 0xFE && (b1 & 0xC0) == 0x80) || (b0 == 0xFE && (b1 & 0xC0) == 0xC0)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isDisallowedIpv4Bytes(int b0, int b1) {
        // 0.0.0.0/8, 10.0.0.0/8, 100.64.0.0/10 (CGNAT), 127.0.0.0/8, 169.254.0.0/16 (Metadata),
        // 172.16.0.0/12, 192.168.0.0/16, 198.18.0.0/15
        return b0 == 0
                || b0 == 10
                || (b0 == 100 && b1 >= 64 && b1 <= 127)
                || b0 == 127
                || (b0 == 169 && b1 == 254)
                || (b0 == 172 && b1 >= 16 && b1 <= 31)
                || (b0 == 192 && b1 == 168)
                || (b0 == 198 && (b1 == 18 || b1 == 19));
    }

    public static class DnsResolutionException extends RuntimeException {
        public DnsResolutionException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
