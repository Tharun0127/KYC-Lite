package com.kyclite.onboarding.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Signing material for the stub token issuer.
 *
 * <p>The secret has a development default so the stack starts with no configuration, and
 * the application refuses to start on any other profile without an explicit value -- a
 * committed signing key that reaches an environment is the classic way this shortcut
 * turns into an incident.
 *
 * @param secret HMAC-SHA256 signing key, at least 32 bytes
 * @param ttl how long an issued token stays valid
 * @param issuer the `iss` claim
 */
@ConfigurationProperties(prefix = "kyc.jwt")
public record JwtProperties(String secret, Duration ttl, String issuer) {

    public static final String DEVELOPMENT_SECRET =
            "kyc-lite-development-signing-key-not-for-any-real-environment";

    public JwtProperties {
        secret = secret == null || secret.isBlank() ? DEVELOPMENT_SECRET : secret;
        ttl = ttl == null ? Duration.ofHours(8) : ttl;
        issuer = issuer == null ? "kyc-lite" : issuer;
    }
}
