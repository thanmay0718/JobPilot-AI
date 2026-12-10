package com.placementpilot.backend.health.controller;

import com.placementpilot.backend.health.dto.HealthResponse;
import com.placementpilot.backend.health.service.HealthService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HealthControllerTest {

    @Mock
    private HealthService healthService;

    @InjectMocks
    private HealthController healthController;

    @Test
    void checkHealthReturnsServicePayload() {
        HealthResponse expected = new HealthResponse(
                "UP",
                "placementpilot-backend",
                "0.1.0-SNAPSHOT",
                "test",
                Instant.now()
        );
        when(healthService.getHealth()).thenReturn(expected);

        ResponseEntity<HealthResponse> response = healthController.checkHealth();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo(expected);
        verify(healthService).getHealth();
    }
}
