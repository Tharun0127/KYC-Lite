package com.kyclite.onboarding.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A natural person who ultimately owns or controls the applicant. */
@Entity
@Table(name = "ULTIMATE_BENEFICIAL_OWNER")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UltimateBeneficialOwner {

    /** The stake at which an owner is treated as controlling, per the 4th AML Directive. */
    public static final BigDecimal CONTROLLING_STAKE = new BigDecimal("25");

    @Id
    @Column(name = "ID", nullable = false)
    private UUID id;

    /**
     * The owning application. The association itself is managed from ClientApplication
     * via a join column; this read-only mirror exists so the GraphQL batch loader can
     * fetch owners for many applications in one query instead of walking each aggregate.
     */
    @Column(name = "APPLICATION_ID", insertable = false, updatable = false)
    private UUID applicationId;

    @Column(name = "FULL_NAME", nullable = false, length = 200)
    private String fullName;

    @Column(name = "DATE_OF_BIRTH", nullable = false)
    private LocalDate dateOfBirth;

    @Column(name = "NATIONALITY", nullable = false, length = 2)
    private String nationality;

    @Column(name = "OWNERSHIP_PERCENTAGE", nullable = false, precision = 5, scale = 2)
    private BigDecimal ownershipPercentage;

    @Column(name = "IS_PEP", nullable = false)
    @Builder.Default
    private boolean pep = false;

    public boolean isControllingStake() {
        return ownershipPercentage != null && ownershipPercentage.compareTo(CONTROLLING_STAKE) >= 0;
    }
}
