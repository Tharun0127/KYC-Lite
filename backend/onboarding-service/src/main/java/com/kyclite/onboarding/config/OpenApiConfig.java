package com.kyclite.onboarding.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    private static final String BEARER_SCHEME = "bearerAuth";

    @Bean
    public OpenAPI onboardingOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("KYC-Lite Onboarding Service")
                        .version("1.0.0")
                        .description("""
                                Client onboarding case management: Customer Risk Assessment,
                                sanctions hit disposition and the maker-checker approval workflow.

                                Obtain a token from POST /api/v1/auth/login and send it as
                                `Authorization: Bearer <token>`. A MAKER prepares cases; a CHECKER
                                decides them, and never one they prepared themselves.""")
                        .contact(new Contact().name("CLDM Engineering"))
                        .license(new License().name("MIT")))
                .components(new Components().addSecuritySchemes(BEARER_SCHEME,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME));
    }
}
