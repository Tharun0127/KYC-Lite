package com.kyclite.screening.domain;

import com.kyclite.common.enums.ListSource;
import com.kyclite.common.enums.SubjectType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One designated person or entity as published on a sanctions list. */
@Entity
@Table(name = "WATCHLIST_ENTRY")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WatchlistEntry {

    @Id
    @Column(name = "ID", nullable = false)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "SOURCE_LIST", nullable = false, length = 30)
    private ListSource sourceList;

    /** The publisher's own identifier, e.g. the OFAC "ent_num". */
    @Column(name = "SOURCE_UID", nullable = false, length = 64)
    private String sourceUid;

    @Column(name = "PRIMARY_NAME", nullable = false, length = 300)
    private String primaryName;

    @Enumerated(EnumType.STRING)
    @Column(name = "SUBJECT_TYPE", nullable = false, length = 20)
    private SubjectType subjectType;

    @Convert(converter = DelimitedListConverter.class)
    @Column(name = "COUNTRIES", length = 200)
    @Builder.Default
    private List<String> countries = new ArrayList<>();

    @Convert(converter = DelimitedListConverter.class)
    @Column(name = "PROGRAMS", length = 400)
    @Builder.Default
    private List<String> programs = new ArrayList<>();

    @Column(name = "REMARKS", length = 2000)
    private String remarks;

    /**
     * Eagerly fetched: the whole list is read exactly once at startup to build the
     * in-memory index, and every alias is needed for that.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "WATCHLIST_ALIAS", joinColumns = @JoinColumn(name = "ENTRY_ID"))
    @Column(name = "ALIAS_NAME", length = 300)
    @Builder.Default
    private List<String> aliases = new ArrayList<>();

    @Column(name = "LOADED_AT", nullable = false)
    private Instant loadedAt;

    /** Primary name first, then every alias, in a single stream for the indexer. */
    public List<String> allNames() {
        List<String> names = new ArrayList<>(aliases.size() + 1);
        names.add(primaryName);
        names.addAll(aliases);
        return names;
    }
}
