package com.restApi.bankApp.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.security.*;
import org.springframework.context.annotation.*;

@Configuration
public class ApiDocumentation {
    @Bean public OpenAPI bankApi() {
        return new OpenAPI().info(new Info().title("SecureBank Simulation API").version("2.0")
            .description("Fictional banking workflows. Direct API clients obtain an expiring opaque Bearer token from POST /api/auth/login. Hosted browser clients use the bank gateway's HttpOnly session cookie. Financial writes require explicit confirmation and a stable Idempotency-Key. See docs/API.md for examples and simulation policies."))
            .components(new Components().addSecuritySchemes("bankSession",new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("Opaque session")))
            .addSecurityItem(new SecurityRequirement().addList("bankSession"));
    }
}

