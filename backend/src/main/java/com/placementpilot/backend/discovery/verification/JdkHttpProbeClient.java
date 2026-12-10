package com.placementpilot.backend.discovery.verification;

import com.placementpilot.backend.common.exception.BusinessValidationException;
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

/**
 * Direct-socket HTTP/HTTPS probe client that pins connections to the pre-validated {@link InetAddress}
 * with {@link Proxy#NO_PROXY} to prevent DNS rebinding and proxy bypasses.
 */
@Component
public class JdkHttpProbeClient implements HttpProbeClient {

    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 8000;

    @Override
    public ProbeResponse get(URI uri, InetAddress pinnedAddress, int maxBodyBytes) throws IOException {
        long startNanos = System.nanoTime();
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        int port = uri.getPort() != -1 ? uri.getPort() : ("https".equals(scheme) ? 443 : 80);
        String host = uri.getHost();
        String hostHeader = uri.getPort() != -1 ? host + ":" + port : host;
        String pathAndQuery = (uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath())
                + (uri.getRawQuery() != null ? "?" + uri.getRawQuery() : "");

        try (Socket socket = openPinnedSocket(scheme, host, port, pinnedAddress)) {
            OutputStream out = socket.getOutputStream();
            String request = "GET " + pathAndQuery + " HTTP/1.1\r\n"
                    + "Host: " + hostHeader + "\r\n"
                    + "User-Agent: PlacementPilot-Verifier/1.0\r\n"
                    + "Accept: text/html,application/json;q=0.9,*/*;q=0.8\r\n"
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
                    ? readChunkedBounded(in, maxBodyBytes)
                    : readBounded(in, maxBodyBytes);

            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            return new ProbeResponse(
                    statusCode,
                    headers.get("location"),
                    headers.get("content-type"),
                    body,
                    durationMs
            );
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
            throw new BusinessValidationException("Response exceeded maximum allowed verification size of " + maxBytes + " bytes.");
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
            int chunkSize = Integer.parseInt(hex, 16);
            if (chunkSize == 0) {
                break;
            }
            if (total + chunkSize > maxBytes) {
                throw new BusinessValidationException("Response exceeded maximum allowed verification size of " + maxBytes + " bytes.");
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
            readLine(in); // trailing CRLF
        }
        return out.toString(StandardCharsets.UTF_8);
    }
}
