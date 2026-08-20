package com.kyclite.screening.repository;

import com.kyclite.screening.domain.ScreeningResult;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ScreeningResultRepository extends JpaRepository<ScreeningResult, UUID> {

    @EntityGraph(attributePaths = "hits")
    Optional<ScreeningResult> findWithHitsById(UUID id);

    Page<ScreeningResult> findByApplicationIdOrderByScreenedAtDesc(UUID applicationId, Pageable pageable);
}
