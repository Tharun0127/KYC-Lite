package com.kyclite.onboarding.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Jurisdiction risk reference data, seeded by Flyway and read-only at runtime. */
@Entity
@Table(name = "COUNTRY_RISK")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CountryRisk {

    @Id
    @Column(name = "CODE", nullable = false, length = 2)
    private String code;

    @Column(name = "COUNTRY_NAME", nullable = false, length = 100)
    private String countryName;

    @Column(name = "RISK_SCORE", nullable = false)
    private int riskScore;

    /** NONE, GREY_LIST or BLACK_LIST as published by the FATF. */
    @Column(name = "FATF_STATUS", nullable = false, length = 20)
    private String fatfStatus;
}
