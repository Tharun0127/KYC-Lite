package com.kyclite.onboarding.domain;

/** The journalled actions. One value per thing a regulator would ask us to evidence. */
public enum AuditEventType {
    APPLICATION_CREATED,
    APPLICATION_UPDATED,
    APPLICATION_SUBMITTED,
    SCREENING_COMPLETED,
    SCREENING_DEFERRED,
    RISK_ASSESSED,
    HIT_DISPOSITIONED,
    APPLICATION_APPROVED,
    APPLICATION_REJECTED
}
