package com.kyclite.screening.config;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The JDK HTTP client used for the live sanctions-list download.
 *
 * <p>Exposed as a bean rather than constructed inline so tests can substitute a client
 * pointed at WireMock without touching production wiring.
 */
@Configuration
public class HttpClientConfig {

    @Bean
    public HttpClient sanctionsFeedHttpClient() {
        return HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }
}
