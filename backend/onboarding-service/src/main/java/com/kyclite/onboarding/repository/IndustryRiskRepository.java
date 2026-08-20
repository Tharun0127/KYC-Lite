package com.kyclite.onboarding.repository;

import com.kyclite.onboarding.domain.IndustryRisk;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IndustryRiskRepository extends JpaRepository<IndustryRisk, String> {

    List<IndustryRisk> findAllByOrderByDescriptionAsc();
}
