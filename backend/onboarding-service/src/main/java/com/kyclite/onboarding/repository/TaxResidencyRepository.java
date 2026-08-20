package com.kyclite.onboarding.repository;

import com.kyclite.onboarding.domain.TaxResidency;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Batch-loading counterpart to {@link BeneficialOwnerRepository}. */
public interface TaxResidencyRepository extends JpaRepository<TaxResidency, UUID> {

    List<TaxResidency> findByApplicationIdIn(Collection<UUID> applicationIds);
}
