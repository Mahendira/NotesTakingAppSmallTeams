package com.smallteams.notes.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    public static final String BEARER_SCHEME_NAME = "bearerAuth";

    @Bean
    public OpenAPI notesTakingOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Notes Taking API for Small Teams")
                        .version("1.0.0")
                        .description("""
                                Production-ready Notes Taking REST API with JWT Bearer authentication,
                                Google OAuth2/OIDC support, strict per-user note ownership, and optional AI summarization.

                                **Quick Start in Swagger UI:**
                                1. Call `POST /api/auth/register` (or `POST /api/auth/login`) to obtain an `accessToken`.
                                2. Click **Authorize** at the top right and paste the `accessToken`.
                                3. Execute protected `/api/users/me` and `/api/notes/**` endpoints.
                                """))
                .components(new Components()
                        .addSecuritySchemes(
                                BEARER_SCHEME_NAME,
                                new SecurityScheme()
                                        .name(BEARER_SCHEME_NAME)
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")
                                        .description("Paste the JWT accessToken from /api/auth/register, /api/auth/login, or Google OAuth2 login.")));
    }
}
