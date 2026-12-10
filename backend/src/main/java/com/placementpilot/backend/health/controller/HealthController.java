package com.placementpilot.backend.health.controller;

import com.placementpilot.backend.health.dto.HealthResponse;
import com.placementpilot.backend.health.service.HealthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Initial health-check REST controller.
 */
@RestController
@RequestMapping("/api/v1/health")
@Tag(name = "Health", description = "Service health and readiness endpoints")
public class HealthController {

    private final HealthService healthService;

    public HealthController(HealthService healthService) {
        this.healthService = healthService;
    }

    @GetMapping
    @Operation(summary = "Get backend service health status")
    public ResponseEntity<HealthResponse> checkHealth() {
        return ResponseEntity.ok(healthService.getHealth());
    }
}
