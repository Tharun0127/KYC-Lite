package com.kyclite.onboarding.domain;

/**
 * Legal form of the applicant, and the structural-opacity score it attracts.
 *
 * <p>Listed companies and sole traders are transparent by construction; a trust sits at
 * the opposite end because the controlling mind is not visible from the register.
 * The score is carried here so the Java risk engine and the PL/SQL package have a
 * single documented source for the same mapping.
 */
public enum EntityType {
    SOLE_PROPRIETOR(1),
    PUBLIC_LISTED(1),
    PRIVATE_LIMITED(2),
    PARTNERSHIP(2),
    NGO(4),
    TRUST(5);

    private final int structureScore;

    EntityType(int structureScore) {
        this.structureScore = structureScore;
    }

    /** Structural opacity on the 1-5 reference scale. */
    public int structureScore() {
        return structureScore;
    }
}
