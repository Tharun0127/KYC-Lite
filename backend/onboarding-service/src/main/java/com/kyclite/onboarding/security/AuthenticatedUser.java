package com.kyclite.onboarding.security;

import com.kyclite.common.enums.Role;

/** The caller behind the current request, as asserted by their token. */
public record AuthenticatedUser(String username, Role role) {

    public boolean isChecker() {
        return role == Role.CHECKER;
    }

    public boolean isMaker() {
        return role == Role.MAKER;
    }
}
