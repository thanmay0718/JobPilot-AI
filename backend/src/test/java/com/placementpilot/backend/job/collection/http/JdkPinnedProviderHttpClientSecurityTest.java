package com.placementpilot.backend.job.collection.http;

import com.placementpilot.backend.discovery.verification.UrlSafetyValidator;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JdkPinnedProviderHttpClientSecurityTest {

    private final UrlSafetyValidator urlSafetyValidator = new UrlSafetyValidator();
    private final JdkPinnedProviderHttpClient client = new JdkPinnedProviderHttpClient(urlSafetyValidator);

    @Test
    void rejectsUnapprovedHostsLoopbackMetadataAndNonHttps() {
        assertThatThrownBy(() -> client.get(URI.create("https://evil.example.com/jobs"), 1024))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> client.get(URI.create("http://boards-api.greenhouse.io/v1/boards/acme/jobs"), 1024))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> client.get(URI.create("https://169.254.169.254/latest/meta-data/"), 1024))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> client.get(URI.create("https://127.0.0.1/admin"), 1024))
                .isInstanceOf(IOException.class);
    }
}
