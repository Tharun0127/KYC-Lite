package com.kyclite.onboarding.security;

import com.kyclite.common.error.ErrorCode;
import com.kyclite.common.error.KycException;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Single point of access to the caller identity.
 *
 * <p>Services and the audit aspect both need it; reading the SecurityContext in two
 * places would eventually mean two different answers about who is acting.
 */
@Service
public class CurrentUserService {

    public Optional<AuthenticatedUser> find() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return Optional.empty();
        }
        return authentication.getPrincipal() instanceof AuthenticatedUser user
                ? Optional.of(user)
                : Optional.empty();
    }

    /** @throws KycException UNAUTHENTICATED when no verified token is on the request */
    public AuthenticatedUser require() {
        return find().orElseThrow(() -> new KycException(ErrorCode.UNAUTHENTICATED));
    }
}
