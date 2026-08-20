package com.kyclite.onboarding.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * The onboarding case file: everything a checker needs to decide whether the bank
 * takes this client on.
 *
 * <p>Status changes are never applied by setting {@link #status} from a service; they go
 * through the state objects in {@code com.kyclite.onboarding.state}, which is what stops
 * an illegal transition from being one careless assignment away.
 */
@Entity
@Table(name = "CLIENT_APPLICATION")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClientApplication {

    @Id
    @Column(name = "ID", nullable = false)
    private UUID id;

    @Column(name = "LEGAL_NAME", nullable = false, length = 300)
    private String legalName;

    @Enumerated(EnumType.STRING)
    @Column(name = "ENTITY_TYPE", nullable = false, length = 30)
    private EntityType entityType;

    @Column(name = "COUNTRY_OF_INCORPORATION", nullable = false, length = 2)
    private String countryOfIncorporation;

    @Column(name = "COUNTRY_OF_OPERATION", nullable = false, length = 2)
    private String countryOfOperation;

    @Column(name = "INDUSTRY_CODE", nullable = false, length = 20)
    private String industryCode;

    @Column(name = "ANNUAL_TURNOVER_USD", nullable = false, precision = 18, scale = 2)
    private BigDecimal annualTurnoverUsd;

    @Column(name = "EXPECTED_MONTHLY_VOLUME_USD", nullable = false, precision = 18, scale = 2)
    private BigDecimal expectedMonthlyVolumeUsd;

    /** True when the applicant itself is a politically exposed person. */
    @Column(name = "IS_PEP", nullable = false)
    @Builder.Default
    private boolean pep = false;

    /** Depth of the ownership chain above the applicant. */
    @Column(name = "OWNERSHIP_LAYERS", nullable = false)
    @Builder.Default
    private int ownershipLayers = 1;

    @Enumerated(EnumType.STRING)
    @Column(name = "STATUS", nullable = false, length = 20)
    @Builder.Default
    private ApplicationStatus status = ApplicationStatus.DRAFT;

    @Column(name = "RISK_SCORE")
    private Integer riskScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "RISK_RATING", length = 10)
    private RiskRating riskRating;

    @Column(name = "MAKER_ID", nullable = false, length = 64)
    private String makerId;

    /** Set only when a checker approves or rejects; never equal to {@link #makerId}. */
    @Column(name = "CHECKER_ID", length = 64)
    private String checkerId;

    @Column(name = "CREATED_AT", nullable = false)
    private Instant createdAt;

    @Column(name = "UPDATED_AT", nullable = false)
    private Instant updatedAt;

    /**
     * Guards against two checkers acting on the same case from stale screens; a losing
     * write surfaces as 409 OPTIMISTIC_LOCK_CONFLICT rather than silently overwriting.
     */
    @Version
    @Column(name = "VERSION", nullable = false)
    private long version;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @JoinColumn(name = "APPLICATION_ID", nullable = false)
    @Builder.Default
    private List<UltimateBeneficialOwner> beneficialOwners = new ArrayList<>();

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @JoinColumn(name = "APPLICATION_ID", nullable = false)
    @Builder.Default
    private List<TaxResidency> taxResidencies = new ArrayList<>();

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = createdAt == null ? now : createdAt;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    /** True when the applicant or any beneficial owner is politically exposed. */
    public boolean hasPepExposure() {
        return pep || beneficialOwners.stream().anyMatch(UltimateBeneficialOwner::isPep);
    }

    /**
     * True when at least one beneficial owner holds a controlling stake.
     *
     * <p>A structure with no identifiable 25% owner hides its true controller, which the
     * CRA treats as a standalone red flag rather than a matter of degree.
     */
    public boolean hasIdentifiedController() {
        return beneficialOwners.stream().anyMatch(UltimateBeneficialOwner::isControllingStake);
    }

    public BigDecimal totalOwnershipPercentage() {
        return beneficialOwners.stream()
                .map(UltimateBeneficialOwner::getOwnershipPercentage)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public void replaceBeneficialOwners(List<UltimateBeneficialOwner> owners) {
        beneficialOwners.clear();
        beneficialOwners.addAll(owners);
    }

    public void replaceTaxResidencies(List<TaxResidency> residencies) {
        taxResidencies.clear();
        taxResidencies.addAll(residencies);
    }
}
