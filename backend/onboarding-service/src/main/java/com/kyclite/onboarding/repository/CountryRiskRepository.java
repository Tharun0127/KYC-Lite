package com.kyclite.onboarding.repository;

import com.kyclite.onboarding.domain.CountryRisk;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CountryRiskRepository extends JpaRepository<CountryRisk, String> {

    List<CountryRisk> findAllByOrderByCountryNameAsc();
}
