package com.kyclite.onboarding.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Where the screening service lives and how long we are prepared to wait for it.
 *
 * @param baseUrl root URL of the screening service
 * @param connectTimeout ceiling on establishing the connection
 * @param readTimeout ceiling on the screening call itself; a full case with many
 *        beneficial owners is the slow path this has to accommodate
 */
@ConfigurationProperties(prefix = "kyc.screening-client")
public record ScreeningClientProperties(
        String baseUrl,
        Duration connectTimeout,
        Duration readTimeout) {

    public ScreeningClientProperties {
        baseUrl = baseUrl == null ? "http://localhost:8082" : baseUrl;
        connectTimeout = connectTimeout == null ? Duration.ofSeconds(3) : connectTimeout;
        readTimeout = readTimeout == null ? Duration.ofSeconds(10) : readTimeout;
    }
}
