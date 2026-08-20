package com.kyclite.onboarding.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A jurisdiction the applicant is tax resident in, with its reporting flags.
 *
 * <p>FATCA and CRS are separate regimes with separate triggers, so the two flags are
 * recorded independently rather than derived from the country.
 */
@Entity
@Table(name = "TAX_RESIDENCY")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaxResidency {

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

    @Column(name = "COUNTRY", nullable = false, length = 2)
    private String country;

    /** Taxpayer identification number as issued by {@link #country}. */
    @Column(name = "TIN", nullable = false, length = 50)
    private String tin;

    @Column(name = "CRS_REPORTABLE", nullable = false)
    @Builder.Default
    private boolean crsReportable = false;

    @Column(name = "FATCA_REPORTABLE", nullable = false)
    @Builder.Default
    private boolean fatcaReportable = false;
}
