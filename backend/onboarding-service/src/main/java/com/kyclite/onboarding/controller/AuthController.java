package com.kyclite.onboarding.controller;

import com.kyclite.common.constants.ApiConstants;
import com.kyclite.onboarding.security.AuthRequests;
import com.kyclite.onboarding.security.JwtService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Stub token issuance.
 *
 * <p>Any username is accepted with whatever role it asks for. That is the deliberate
 * shortcut this project takes -- see the README's "Out of scope" section -- so that the
 * maker-checker controls, which are the actual subject, can be exercised without
 * building an identity provider around them. Everything downstream of the token is real.
 */
@RestController
@RequestMapping(ApiConstants.API_V1 + "/auth")
@Tag(name = "Authentication", description = "Stub token issuance standing in for a corporate IdP")
@SecurityRequirements
public class AuthController {

    private final JwtService jwtService;

    public AuthController(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @PostMapping("/login")
    @Operation(
            summary = "Issue a bearer token",
            description = "No password is checked. Pick a username and the role to act in.")
    public AuthRequests.Token login(@Valid @RequestBody AuthRequests.Login request) {
        return jwtService.issue(request.username().trim(), request.role());
    }
}
