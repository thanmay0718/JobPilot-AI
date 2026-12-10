package com.placementpilot.backend.discovery.verification;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.company.entity.CareersVerificationStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpTimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CareersUrlVerificationServiceTest {

    @Mock
    private HttpProbeClient httpProbeClient;

    private CareersUrlVerificationService service;

    @BeforeEach
    void setUp() {
        UrlSafetyValidator.DnsResolver resolver = host -> switch (host) {
            case "careers.example.com" -> new InetAddress[]{InetAddress.getByAddress(host, new byte[]{93, (byte) 184, (byte) 216, 34})};
            case "boards.greenhouse.io" -> new InetAddress[]{InetAddress.getByAddress(host, new byte[]{104, 16, 10, 1})};
            case "ipv6-public.example.com" -> new InetAddress[]{InetAddress.getByName("2606:2800:220:1:248:1893:25c8:1946")};
            case "ipv6-private.example.com" -> new InetAddress[]{InetAddress.getByName("fd12:3456:789a::1")};
            case "ipv4-mapped-v6.example.com" -> new InetAddress[]{
                    InetAddress.getByAddress(host, new byte[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, (byte) 0xff, (byte) 0xff, 127, 0, 0, 1})
            };
            case "mixed-dns.example.com" -> new InetAddress[]{
                    InetAddress.getByAddress(host, new byte[]{93, (byte) 184, (byte) 216, 34}),
                    InetAddress.getByAddress(host, new byte[]{(byte) 192, (byte) 168, 1, 10})
            };
            case "internal.example.com" -> new InetAddress[]{InetAddress.getByAddress(host, new byte[]{10, 0, 0, 5})};
            case "loopback.example.com" -> new InetAddress[]{InetAddress.getByAddress(host, new byte[]{127, 0, 0, 1})};
            case "metadata.example.com" -> new InetAddress[]{InetAddress.getByAddress(host, new byte[]{(byte) 169, (byte) 254, (byte) 169, (byte) 254})};
            case "missing.example.invalid" -> throw new UnknownHostException(host);
            default -> new InetAddress[]{InetAddress.getByAddress(host, new byte[]{93, (byte) 184, (byte) 216, 35})};
        };
        service = new CareersUrlVerificationService(new UrlSafetyValidator(resolver), httpProbeClient);
    }

    @Test
    void verifiesPublicIpv4CareersUrlAndPinsAddress() throws Exception {
        InetAddress expectedIp = InetAddress.getByAddress("careers.example.com", new byte[]{93, (byte) 184, (byte) 216, 34});
        when(httpProbeClient.get(any(URI.class), eq(expectedIp), anyInt()))
                .thenReturn(new HttpProbeClient.ProbeResponse(200, null, "text/html", "<html>Careers - Open Jobs</html>", 45));

        CareersVerificationResult result = service.verify("https://careers.example.com/jobs");

        assertThat(result.status()).isEqualTo(CareersVerificationStatus.VERIFIED);
        verify(httpProbeClient).get(URI.create("https://careers.example.com/jobs"), expectedIp, CareersUrlVerificationService.MAX_BODY_BYTES);
    }

    @Test
    void verifiesPublicIpv6CareersUrl() throws Exception {
        InetAddress expectedIpv6 = InetAddress.getByName("2606:2800:220:1:248:1893:25c8:1946");
        when(httpProbeClient.get(any(URI.class), eq(expectedIpv6), anyInt()))
                .thenReturn(new HttpProbeClient.ProbeResponse(200, null, "text/html", "<html>Careers</html>", 25));

        CareersVerificationResult result = service.verify("https://ipv6-public.example.com/careers");

        assertThat(result.status()).isEqualTo(CareersVerificationStatus.VERIFIED);
    }

    @Test
    void blocksPrivateIpv4LoopbackPrivateIpv6Ipv4MappedIpv6AndMetadata() {
        assertThat(service.verify("http://internal.example.com/careers").errorCategory()).isEqualTo("UNSAFE_OR_INVALID_URL");
        assertThat(service.verify("http://loopback.example.com/careers").errorCategory()).isEqualTo("UNSAFE_OR_INVALID_URL");
        assertThat(service.verify("http://ipv6-private.example.com/careers").errorCategory()).isEqualTo("UNSAFE_OR_INVALID_URL");
        assertThat(service.verify("http://ipv4-mapped-v6.example.com/careers").errorCategory()).isEqualTo("UNSAFE_OR_INVALID_URL");
        assertThat(service.verify("http://metadata.example.com/latest/meta-data/").errorCategory()).isEqualTo("UNSAFE_OR_INVALID_URL");
        assertThat(service.verify("http://localhost:8080/careers").errorCategory()).isEqualTo("UNSAFE_OR_INVALID_URL");
        verifyNoInteractions(httpProbeClient);
    }

    @Test
    void blocksDnsResolvingToMultipleAddressesWhenAnyIsPrivate() {
        CareersVerificationResult result = service.verify("https://mixed-dns.example.com/careers");
        assertThat(result.status()).isEqualTo(CareersVerificationStatus.REQUIRES_MANUAL_REVIEW);
        assertThat(result.errorCategory()).isEqualTo("UNSAFE_OR_INVALID_URL");
        verifyNoInteractions(httpProbeClient);
    }

    @Test
    void preventsDnsRebindingByPinningFirstValidatedAddress() throws Exception {
        InetAddress publicIp = InetAddress.getByAddress("rebind.example.com", new byte[]{93, (byte) 184, (byte) 216, 34});
        InetAddress privateIp = InetAddress.getByAddress("rebind.example.com", new byte[]{127, 0, 0, 1});
        AtomicInteger lookupCount = new AtomicInteger(0);

        UrlSafetyValidator rebindValidator = new UrlSafetyValidator(host ->
                lookupCount.incrementAndGet() == 1 ? new InetAddress[]{publicIp} : new InetAddress[]{privateIp}
        );
        CareersUrlVerificationService rebindService = new CareersUrlVerificationService(rebindValidator, httpProbeClient);

        when(httpProbeClient.get(URI.create("https://rebind.example.com/jobs"), publicIp, CareersUrlVerificationService.MAX_BODY_BYTES))
                .thenReturn(new HttpProbeClient.ProbeResponse(200, null, "text/html", "<html>Careers</html>", 20));

        CareersVerificationResult result = rebindService.verify("https://rebind.example.com/jobs");

        assertThat(result.status()).isEqualTo(CareersVerificationStatus.VERIFIED);
        // Proves connection used the pinned publicIp, never the rebound 127.0.0.1
        verify(httpProbeClient).get(URI.create("https://rebind.example.com/jobs"), publicIp, CareersUrlVerificationService.MAX_BODY_BYTES);
    }

    @Test
    void detectsAndRejectsRedirectLoop() throws Exception {
        when(httpProbeClient.get(eq(URI.create("https://careers.example.com/a")), any(), anyInt()))
                .thenReturn(new HttpProbeClient.ProbeResponse(302, "https://careers.example.com/b", null, "", 5));
        when(httpProbeClient.get(eq(URI.create("https://careers.example.com/b")), any(), anyInt()))
                .thenReturn(new HttpProbeClient.ProbeResponse(302, "https://careers.example.com/a", null, "", 5));

        CareersVerificationResult result = service.verify("https://careers.example.com/a");

        assertThat(result.status()).isEqualTo(CareersVerificationStatus.REQUIRES_MANUAL_REVIEW);
        assertThat(result.errorCategory()).isEqualTo("REDIRECT_LOOP");
    }

    @Test
    void followsValidRedirectAndBlocksRedirectToPrivateIp() throws Exception {
        when(httpProbeClient.get(eq(URI.create("https://careers.example.com/")), any(), anyInt()))
                .thenReturn(new HttpProbeClient.ProbeResponse(301, "https://boards.greenhouse.io/example", null, "", 12));
        when(httpProbeClient.get(eq(URI.create("https://boards.greenhouse.io/example")), any(), anyInt()))
                .thenReturn(new HttpProbeClient.ProbeResponse(200, null, "text/html", "<html>Greenhouse job board</html>", 30));

        CareersVerificationResult redirected = service.verify("https://careers.example.com");
        assertThat(redirected.status()).isEqualTo(CareersVerificationStatus.REDIRECTED);

        when(httpProbeClient.get(eq(URI.create("https://careers.example.com/go")), any(), anyInt()))
                .thenReturn(new HttpProbeClient.ProbeResponse(302, "http://internal.example.com/admin", null, "", 10));
        CareersVerificationResult blockedRedirect = service.verify("https://careers.example.com/go");
        assertThat(blockedRedirect.errorCategory()).isEqualTo("UNSAFE_REDIRECT");
    }

    @Test
    void handles404TimeoutDnsFailureInvalidSchemeAndOversizedResponse() throws Exception {
        when(httpProbeClient.get(eq(URI.create("https://careers.example.com/missing")), any(), anyInt()))
                .thenReturn(new HttpProbeClient.ProbeResponse(404, null, "text/html", "Not Found", 15));
        assertThat(service.verify("https://careers.example.com/missing").status()).isEqualTo(CareersVerificationStatus.UNAVAILABLE);

        when(httpProbeClient.get(eq(URI.create("https://careers.example.com/slow")), any(), anyInt()))
                .thenThrow(new HttpTimeoutException("timed out"));
        assertThat(service.verify("https://careers.example.com/slow").errorCategory()).isEqualTo("TIMEOUT");

        assertThat(service.verify("https://missing.example.invalid/careers").errorCategory()).isEqualTo("DNS_FAILURE");
        assertThat(service.verify("ftp://careers.example.com/jobs").errorCategory()).isEqualTo("UNSAFE_OR_INVALID_URL");

        when(httpProbeClient.get(eq(URI.create("https://careers.example.com/huge")), any(), anyInt()))
                .thenThrow(new BusinessValidationException("Response exceeded maximum allowed verification size"));
        assertThat(service.verify("https://careers.example.com/huge").errorCategory()).isEqualTo("RESPONSE_TOO_LARGE");
    }
}
