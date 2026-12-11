package com.placementpilot.backend.job.collection.http;

import com.placementpilot.backend.discovery.verification.UrlSafetyValidator;
import org.springframework.stereotype.Component;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pinned-socket HTTP client for public provider job board APIs. Mirrors the SSRF posture of
 * {@link com.placementpilot.backend.discovery.verification.JdkHttpProbeClient}: validates the URL,
 * enforces an approved provider hostname allowlist over HTTPS,
 * pins the resolved IP ({@link Proxy#NO_PROXY}) to prevent DNS rebinding, uses bounded reads,
 * and never follows redirects (provider API endpoints do not redirect; a 3xx is surfaced as-is).
 */
@Component
public class JdkPinnedProviderHttpClient implements ProviderHttpClient {

    static final int CONNECT_TIMEOUT_MS = 5000;
    static final int READ_TIMEOUT_MS = 30000;
    static final Set<String> APPROVED_PROVIDER_HOSTS = Set.of(
            "boards-api.greenhouse.io",
            "api.lever.co",
            "api.ashbyhq.com"
    );

    private final UrlSafetyValidator urlSafetyValidator;

    public JdkPinnedProviderHttpClient(UrlSafetyValidator urlSafetyValidator) {
        this.urlSafetyValidator = urlSafetyValidator;
    }

    @Override
    public ProviderHttpResponse get(URI uri, int maxResponseBytes) throws IOException, InterruptedException {
        long startNanos = System.nanoTime();
        if (uri == null || uri.getHost() == null || !"https".equalsIgnoreCase(uri.getScheme())) {
            throw new IOException("Provider requests must use HTTPS with a valid host.");
        }
        String requestedHost = uri.getHost().toLowerCase(Locale.ROOT);
        if (!APPROVED_PROVIDER_HOSTS.contains(requestedHost)) {
            throw new IOException("Host is not an approved provider API hostname: " + requestedHost);
        }
        UrlSafetyValidator.ValidatedTarget target = urlSafetyValidator.validateAndPin(uri.toString());
        URI validated = target.uri();
        String scheme = validated.getScheme().toLowerCase(Locale.ROOT);
        int port = validated.getPort() != -1 ? validated.getPort() : ("https".equals(scheme) ? 443 : 80);
        String host = validated.getHost();
        String hostHeader = validated.getPort() != -1 ? host + ":" + port : host;
        String pathAndQuery = (validated.getRawPath() == null || validated.getRawPath().isEmpty() ? "/" : validated.getRawPath())
                + (validated.getRawQuery() != null ? "?" + validated.getRawQuery() : "");

        try (Socket socket = openPinnedSocket(scheme, host, port, target.pinnedAddress())) {
            OutputStream out = socket.getOutputStream();
            String request = "GET " + pathAndQuery + " HTTP/1.1\r\n"
                    + "Host: " + hostHeader + "\r\n"
                    + "User-Agent: PlacementPilot-Collector/1.0\r\n"
                    + "Accept: application/json\r\n"
                    + "Accept-Encoding: identity\r\n"
                    + "Connection: close\r\n\r\n";
            out.write(request.getBytes(StandardCharsets.US_ASCII));
            out.flush();

            BufferedInputStream in = new BufferedInputStream(socket.getInputStream());
            String statusLine = readLine(in);
            if (statusLine == null || !statusLine.startsWith("HTTP/")) {
                throw new IOException("Invalid HTTP response status line.");
            }
            int statusCode = parseStatusCode(statusLine);

            Map<String, String> headers = new HashMap<>();
            String line;
            while ((line = readLine(in)) != null && !line.isEmpty()) {
                int colon = line.indexOf(':');
                if (colon > 0) {
                    headers.put(line.substring(0, colon).trim().toLowerCase(Locale.ROOT),
                            line.substring(colon + 1).trim());
                }
            }

            boolean chunked = "chunked".equalsIgnoreCase(headers.get("transfer-encoding"));
            String body = chunked
                    ? readChunkedBounded(in, maxResponseBytes)
                    : readBounded(in, maxResponseBytes);

            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            return new ProviderHttpResponse(statusCode, body, durationMs);
        }
    }

    private static Socket openPinnedSocket(String scheme, String host, int port, InetAddress pinnedAddress)
            throws IOException {
        Socket raw = new Socket(Proxy.NO_PROXY);
        raw.setSoTimeout(READ_TIMEOUT_MS);
        raw.connect(new InetSocketAddress(pinnedAddress, port), CONNECT_TIMEOUT_MS);

        if (!"https".equals(scheme)) {
            return raw;
        }

        SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
        SSLSocket sslSocket = (SSLSocket) factory.createSocket(raw, host, port, true);
        sslSocket.setSoTimeout(READ_TIMEOUT_MS);
        SSLParameters params = sslSocket.getSSLParameters();
        params.setEndpointIdentificationAlgorithm("HTTPS");
        params.setServerNames(List.of(new SNIHostName(host)));
        sslSocket.setSSLParameters(params);
        sslSocket.startHandshake();
        return sslSocket;
    }

    private static int parseStatusCode(String statusLine) throws IOException {
        String[] parts = statusLine.split(" ", 3);
        if (parts.length < 2) {
            throw new IOException("Malformed HTTP status line.");
        }
        try {
            return Integer.parseInt(parts[1]);
        } catch (NumberFormatException ex) {
            throw new IOException("Invalid HTTP status code.", ex);
        }
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream(128);
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') {
                break;
            }
            if (b != '\r') {
                buf.write(b);
            }
            if (buf.size() > 8192) {
                throw new IOException("HTTP header line too long.");
            }
        }
        if (b == -1 && buf.size() == 0) {
            return null;
        }
        return buf.toString(StandardCharsets.ISO_8859_1);
    }

    private static String readBounded(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(maxBytes, 8192));
        byte[] buf = new byte[4096];
        int remaining = maxBytes;
        int read;
        while (remaining > 0 && (read = in.read(buf, 0, Math.min(buf.length, remaining))) != -1) {
            out.write(buf, 0, read);
            remaining -= read;
        }
        if (in.read() != -1) {
            throw new ResponseTooLargeException("Provider response exceeded maximum allowed size of " + maxBytes + " bytes.");
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    private static String readChunkedBounded(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(maxBytes, 8192));
        int total = 0;
        while (true) {
            String sizeLine = readLine(in);
            if (sizeLine == null) {
                break;
            }
            int semi = sizeLine.indexOf(';');
            String hex = (semi >= 0 ? sizeLine.substring(0, semi) : sizeLine).trim();
            if (hex.isEmpty()) {
                continue;
            }
            int chunkSize;
            try {
                chunkSize = Integer.parseInt(hex, 16);
            } catch (NumberFormatException ex) {
                throw new IOException("Malformed chunked response size.");
            }
            if (chunkSize == 0) {
                break;
            }
            if (total + chunkSize > maxBytes) {
                throw new ResponseTooLargeException("Provider response exceeded maximum allowed size of " + maxBytes + " bytes.");
            }
            byte[] chunkBuf = new byte[chunkSize];
            int offset = 0;
            while (offset < chunkSize) {
                int r = in.read(chunkBuf, offset, chunkSize - offset);
                if (r == -1) {
                    throw new IOException("Unexpected EOF in chunked response.");
                }
                offset += r;
            }
            out.write(chunkBuf, 0, chunkSize);
            total += chunkSize;
            readLine(in);
        }
        return out.toString(StandardCharsets.UTF_8);
    }
}
