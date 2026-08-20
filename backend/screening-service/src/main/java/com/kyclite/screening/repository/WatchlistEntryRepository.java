package com.kyclite.screening.repository;

import com.kyclite.screening.domain.WatchlistEntry;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface WatchlistEntryRepository extends JpaRepository<WatchlistEntry, UUID> {

    /**
     * Full read for index construction. The alias collection is eager, so a plain
     * findAll would issue one query per row; the fetch join collapses that to one.
     */
    @Query("select distinct e from WatchlistEntry e left join fetch e.aliases")
    List<WatchlistEntry> findAllWithAliases();

    Page<WatchlistEntry> findByPrimaryNameContainingIgnoreCase(String fragment, Pageable pageable);
}
