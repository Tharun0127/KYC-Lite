package com.kyclite.onboarding.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.kyclite.common.enums.Role;
import com.kyclite.onboarding.config.JwtProperties;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Token issuance and verification.
 *
 * <p>Issuance is a stub, but verification is not: these tests pin the properties the rest
 * of the security model depends on -- a token this service did not sign, or has expired,
 * or that claims an unknown role, must not authenticate anyone.
 */
class JwtServiceTest {

    private static final String SECRET = "unit-test-signing-key-that-is-at-least-32-bytes";

    private final JwtService jwtService =
            new JwtService(new JwtProperties(SECRET, Duration.ofHours(1), "kyc-lite"));

    @Test
    void issuesATokenThatVerifiesBackToTheSameUser() {
        AuthRequests.Token token = jwtService.issue("alice.maker", Role.MAKER);

        assertThat(token.username()).isEqualTo("alice.maker");
        assertThat(token.role()).isEqualTo(Role.MAKER);
        assertThat(token.expiresAt()).isAfter(Instant.now());

        assertThat(jwtService.verify(token.token()))
                .contains(new AuthenticatedUser("alice.maker", Role.MAKER));
    }

    @Test
    @DisplayName("a token signed with a different key is rejected")
    void rejectsAForeignSignature() {
        String forged = Jwts.builder()
                .subject("mallory")
                .claim("role", "CHECKER")
                .issuer("kyc-lite")
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(
                        "a-completely-different-key-of-sufficient-length".getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertThat(jwtService.verify(forged)).isEmpty();
    }

    @Test
    @DisplayName("an expired token is rejected")
    void rejectsAnExpiredToken() {
        JwtService shortLived =
                new JwtService(new JwtProperties(SECRET, Duration.ofSeconds(-1), "kyc-lite"));

        String expired = shortLived.issue("alice.maker", Role.MAKER).token();

        assertThat(jwtService.verify(expired)).isEmpty();
    }

    @Test
    @DisplayName("a token from another issuer is rejected")
    void rejectsAnotherIssuer() {
        JwtService otherIssuer =
                new JwtService(new JwtProperties(SECRET, Duration.ofHours(1), "some-other-system"));

        assertThat(jwtService.verify(otherIssuer.issue("alice.maker", Role.MAKER).token())).isEmpty();
    }

    @Test
    @DisplayName("a token carrying an unrecognised role is rejected rather than defaulted")
    void rejectsAnUnknownRole() {
        String odd = Jwts.builder()
                .subject("alice.maker")
                .claim("role", "SUPERUSER")
                .issuer("kyc-lite")
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertThat(jwtService.verify(odd)).isEmpty();
    }

    @Test
    @DisplayName("a token with no subject is rejected")
    void rejectsATokenWithoutASubject() {
        String anonymous = Jwts.builder()
                .claim("role", "MAKER")
                .issuer("kyc-lite")
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertThat(jwtService.verify(anonymous)).isEmpty();
    }

    @Test
    void rejectsGarbage() {
        assertThat(jwtService.verify("not-a-token")).isEmpty();
        assertThat(jwtService.verify("")).isEmpty();
        assertThat(jwtService.verify("a.b.c")).isEmpty();
    }

    @Test
    @DisplayName("the properties record supplies a development default rather than failing to start")
    void appliesDevelopmentDefaults() {
        JwtProperties defaults = new JwtProperties(null, null, null);

        assertThat(defaults.secret()).isEqualTo(JwtProperties.DEVELOPMENT_SECRET);
        assertThat(defaults.ttl()).isEqualTo(Duration.ofHours(8));
        assertThat(defaults.issuer()).isEqualTo("kyc-lite");
    }
}
