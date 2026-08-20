package com.kyclite.onboarding.security;

import com.kyclite.common.enums.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** Payloads for the stub authentication endpoint. */
public final class AuthRequests {

    private AuthRequests() {
    }

    @Schema(description = """
            Any username is accepted with the role the caller asks for. This is a
            deliberate stand-in for a corporate identity provider, not an authentication
            system; see the README's "Out of scope" section.""")
    public record Login(
            @NotBlank @Size(max = 64) String username,
            @NotNull Role role) {
    }

    public record Token(String token, String username, Role role, Instant expiresAt) {
    }
}
