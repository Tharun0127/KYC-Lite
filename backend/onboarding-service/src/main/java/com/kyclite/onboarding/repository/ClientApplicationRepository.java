package com.kyclite.onboarding.repository;

import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.domain.ClientApplication;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface ClientApplicationRepository
        extends JpaRepository<ClientApplication, UUID>, JpaSpecificationExecutor<ClientApplication> {

    /**
     * Status alone, without loading the aggregate.
     *
     * <p>The audit aspect needs the status a transition started from, on every audited
     * call; fetching the whole application with its collections to read one column would
     * make journalling the most expensive part of an approval.
     */
    @Query("select a.status from ClientApplication a where a.id = :id")
    Optional<ApplicationStatus> findStatusById(UUID id);

    List<ClientApplication> findByStatus(ApplicationStatus status);

    long countByStatus(ApplicationStatus status);
}
