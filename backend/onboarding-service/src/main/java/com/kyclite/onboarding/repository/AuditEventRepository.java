package com.kyclite.onboarding.repository;

import com.kyclite.onboarding.domain.AuditEvent;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Append-only by construction: no delete or update method is exposed, and the database
 * trigger rejects either regardless of what any caller attempts.
 */
public interface AuditEventRepository extends JpaRepository<AuditEvent, UUID> {

    Page<AuditEvent> findByApplicationIdOrderByOccurredAtAsc(UUID applicationId, Pageable pageable);

    long countByApplicationId(UUID applicationId);

    /** Batch-loading variant for the GraphQL resolver. */
    java.util.List<AuditEvent> findByApplicationIdInOrderByOccurredAtAsc(
            java.util.Collection<UUID> applicationIds);
}
