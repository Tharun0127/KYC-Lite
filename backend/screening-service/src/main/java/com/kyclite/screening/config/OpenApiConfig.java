package com.kyclite.screening.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI screeningOpenApi() {
        return new OpenAPI().info(new Info()
                .title("KYC-Lite Screening Service")
                .version("1.0.0")
                .description("""
                        Sanctions watchlist storage and fuzzy name matching.

                        Screening covers the applicant entity and every beneficial owner in a
                        single run. Candidates scoring below 85 are discarded, 85-94 are
                        surfaced as potential matches, and 95 or above make the run a
                        confirmed match.""")
                .contact(new Contact().name("CLDM Engineering"))
                .license(new License().name("MIT")));
    }
}
