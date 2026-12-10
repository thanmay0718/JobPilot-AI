package com.placementpilot.backend.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI / Swagger configuration for PlacementPilot AI Backend.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI placementPilotOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("PlacementPilot AI Backend API")
                        .version("v1")
                        .description("Core orchestration and REST API for PlacementPilot AI."));
    }
}
