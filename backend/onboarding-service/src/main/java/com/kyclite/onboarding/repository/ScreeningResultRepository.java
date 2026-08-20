package com.kyclite.onboarding.repository;

import com.kyclite.onboarding.domain.ScreeningResult;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ScreeningResultRepository extends JpaRepository<ScreeningResult, UUID> {

    /** Newest run first; the case file shows the latest screening, not the history. */
    @EntityGraph(attributePaths = "hits")
    List<ScreeningResult> findByApplicationIdOrderByScreenedAtDesc(UUID applicationId);

    /**
     * Counts hits by disposition across every run on the application. Approval gating
     * asks two questions of this, and both must consider all runs, not just the latest:
     * a confirmed match on an earlier run still blocks the case.
     */
    @Query("""
            select count(h) from ScreeningHit h
            where h.result.applicationId = :applicationId
              and h.disposition = com.kyclite.common.enums.HitDisposition.PENDING
            """)
    int countPendingHits(UUID applicationId);

    @Query("""
            select count(h) from ScreeningHit h
            where h.result.applicationId = :applicationId
              and h.disposition = com.kyclite.common.enums.HitDisposition.TRUE_MATCH
            """)
    int countTrueMatchHits(UUID applicationId);

    @Query("select h from ScreeningHit h where h.id = :hitId and h.result.applicationId = :applicationId")
    Optional<com.kyclite.onboarding.domain.ScreeningHit> findHitOnApplication(UUID applicationId, UUID hitId);
}
