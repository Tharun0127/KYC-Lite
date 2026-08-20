package com.kyclite.onboarding.repository;

import com.kyclite.onboarding.domain.UltimateBeneficialOwner;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Exists for the GraphQL batch loader.
 *
 * <p>Beneficial owners are normally reached through the aggregate; loading them for a
 * page of applications that way is one query per application, which is exactly the N+1
 * the batch mapping is there to avoid.
 */
public interface BeneficialOwnerRepository extends JpaRepository<UltimateBeneficialOwner, UUID> {

    List<UltimateBeneficialOwner> findByApplicationIdIn(Collection<UUID> applicationIds);
}
