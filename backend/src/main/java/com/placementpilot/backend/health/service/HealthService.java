package com.placementpilot.backend.health.service;

import com.placementpilot.backend.health.dto.HealthResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Arrays;

/**
 * Service providing application health metadata.
 */
@Service
public class HealthService {

    private final Environment environment;
    private final String applicationName;
    private final String applicationVersion;

    public HealthService(
            Environment environment,
            @Value("${spring.application.name:placementpilot-backend}") String applicationName,
            @Value("${app.version:0.1.0-SNAPSHOT}") String applicationVersion
    ) {
        this.environment = environment;
        this.applicationName = applicationName;
        this.applicationVersion = applicationVersion;
    }

    public HealthResponse getHealth() {
        String[] activeProfiles = environment.getActiveProfiles();
        String profile = activeProfiles.length > 0
                ? String.join(",", Arrays.asList(activeProfiles))
                : "default";

        return new HealthResponse(
                "UP",
                applicationName,
                applicationVersion,
                profile,
                Instant.now()
        );
    }
}
