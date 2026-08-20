package com.kyclite.onboarding.config;

import java.time.Duration;
import org.springframework.boot.web.client.ClientHttpRequestFactorySettings;
import org.springframework.boot.web.client.ClientHttpRequestFactories;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

/**
 * The HTTP client used for the one inter-service hop.
 *
 * <p>Both timeouts are set explicitly. The JDK default is no read timeout at all, which
 * turns a hung screening service into exhausted request threads here -- the circuit
 * breaker never sees a failure to count, because nothing ever fails.
 */
@Configuration
public class RestClientConfig {

    @Bean
    public RestClient screeningRestClient(ScreeningClientProperties properties) {
        ClientHttpRequestFactorySettings settings = ClientHttpRequestFactorySettings.DEFAULTS
                .withConnectTimeout(properties.connectTimeout())
                .withReadTimeout(properties.readTimeout());

        return RestClient.builder()
                .baseUrl(properties.baseUrl())
                .requestFactory(ClientHttpRequestFactories.get(settings))
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    /** Exposed so tests can assert the configured budget without reaching into the client. */
    public static Duration totalBudget(ScreeningClientProperties properties) {
        return properties.connectTimeout().plus(properties.readTimeout());
    }
}
