package com.placementpilot.backend.profile.client;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuration for internal backend-to-AI-service communication.
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.ai-service")
public class AiServiceProperties {

    private String baseUrl = "http://localhost:8000";
    private String serviceKey = "";
    private int connectTimeoutMs = 3000;
    private int readTimeoutMs = 15000;
}
