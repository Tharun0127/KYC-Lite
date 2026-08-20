package com.kyclite.common.error;

import org.springframework.http.HttpStatus;

/**
 * Machine-readable failure catalogue.
 *
 * <p>Clients branch on the {@code errorCode} field of the RFC 7807 body rather than on
 * the HTTP status, because several distinct compliance failures share a status code
 * (both a sanctions block and an optimistic-lock clash are 409).
 */
public enum ErrorCode {

    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Request failed validation"),
    APPLICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "Client application not found"),
    SCREENING_RESULT_NOT_FOUND(HttpStatus.NOT_FOUND, "Screening result not found"),
    HIT_NOT_FOUND(HttpStatus.NOT_FOUND, "Screening hit not found"),
    WATCHLIST_ENTRY_NOT_FOUND(HttpStatus.NOT_FOUND, "Watchlist entry not found"),

    INVALID_STATE_TRANSITION(HttpStatus.CONFLICT, "The requested transition is not legal from the current status"),
    APPLICATION_NOT_EDITABLE(HttpStatus.CONFLICT, "Only a DRAFT application may be edited"),
    SANCTIONS_MATCH_BLOCK(HttpStatus.CONFLICT, "A confirmed sanctions match permanently blocks approval"),
    OPTIMISTIC_LOCK_CONFLICT(HttpStatus.CONFLICT, "The application was modified by another user; reload and retry"),

    UNDISPOSITIONED_HITS(HttpStatus.UNPROCESSABLE_ENTITY, "All screening hits must be dispositioned before approval"),
    OWNERSHIP_EXCEEDS_100(HttpStatus.UNPROCESSABLE_ENTITY, "Total beneficial ownership may not exceed 100 percent"),

    SEGREGATION_OF_DUTIES_VIOLATION(HttpStatus.FORBIDDEN, "The checker may not be the maker of the same application"),
    NOT_OWNING_MAKER(HttpStatus.FORBIDDEN, "Only the owning maker may edit this draft"),
    FORBIDDEN_ROLE(HttpStatus.FORBIDDEN, "The authenticated role may not perform this action"),

    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Authentication is required"),

    SCREENING_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "The screening service is unavailable"),
    WATCHLIST_REFRESH_FAILED(HttpStatus.BAD_GATEWAY, "The upstream sanctions list could not be retrieved");

    private final HttpStatus status;
    private final String defaultDetail;

    ErrorCode(HttpStatus status, String defaultDetail) {
        this.status = status;
        this.defaultDetail = defaultDetail;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultDetail() {
        return defaultDetail;
    }
}
