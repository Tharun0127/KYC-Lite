package com.kyclite.onboarding.security;

import com.kyclite.common.enums.Role;
import com.kyclite.onboarding.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Service;

/**
 * Issues and verifies the stub bearer tokens.
 *
 * <p>The tokens are real JWTs, signed and verified with HMAC-SHA256, so the filter,
 * the role checks and the expiry handling all behave the way they would against a
 * corporate identity provider. What is stubbed is the <em>issuance</em> decision: the
 * login endpoint takes the caller's word for who they are. Swapping in a real IdP means
 * replacing this class and the login endpoint, and nothing else.
 */
@Service
public class JwtService {

    private static final String CLAIM_ROLE = "role";

    private final SecretKey signingKey;
    private final JwtProperties properties;

    public JwtService(JwtProperties properties) {
        this.properties = properties;
        this.signingKey = Keys.hmacShaKeyFor(properties.secret().getBytes(StandardCharsets.UTF_8));
    }

    public AuthRequests.Token issue(String username, Role role) {
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(properties.ttl());

        String token = Jwts.builder()
                .subject(username)
                .claim(CLAIM_ROLE, role.name())
                .issuer(properties.issuer())
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey)
                .compact();

        return new AuthRequests.Token(token, username, role, expiresAt);
    }

    /**
     * @return the caller, or empty when the token is malformed, unsigned by us, expired,
     *         or carries a role this system does not recognise
     */
    public Optional<AuthenticatedUser> verify(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .requireIssuer(properties.issuer())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            String username = claims.getSubject();
            String role = claims.get(CLAIM_ROLE, String.class);
            if (username == null || username.isBlank() || role == null) {
                return Optional.empty();
            }
            return Optional.of(new AuthenticatedUser(username, Role.valueOf(role)));
        } catch (JwtException | IllegalArgumentException e) {
            // Every rejection reason is a 401 to the caller; distinguishing them in the
            // response only helps someone probing for valid tokens.
            return Optional.empty();
        }
    }
}
