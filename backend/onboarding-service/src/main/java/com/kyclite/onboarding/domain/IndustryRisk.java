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

/** Sector risk reference data, seeded by Flyway and read-only at runtime. */
@Entity
@Table(name = "INDUSTRY_RISK")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IndustryRisk {

    @Id
    @Column(name = "CODE", nullable = false, length = 20)
    private String code;

    @Column(name = "DESCRIPTION", nullable = false, length = 150)
    private String description;

    @Column(name = "RISK_SCORE", nullable = false)
    private int riskScore;
}
