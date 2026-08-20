package com.kyclite.screening.domain;

import com.kyclite.common.enums.ListSource;
import com.kyclite.common.enums.SubjectType;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * A candidate match the engine surfaced.
 *
 * <p>There is deliberately no disposition column: the analyst verdict belongs to the
 * onboarding case file, not to the matching engine.
 */
@Entity
@Table(name = "SCREENING_HIT")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ScreeningHit {

    @Id
    @Column(name = "ID", nullable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "RESULT_ID", nullable = false)
    @ToString.Exclude
    private ScreeningResult result;

    @Column(name = "WATCHLIST_ENTRY_ID", nullable = false)
    private UUID watchlistEntryId;

    @Column(name = "SOURCE_UID", nullable = false, length = 64)
    private String sourceUid;

    /** The client-side name that produced this hit: the entity, or one of its UBOs. */
    @Column(name = "SUBJECT_NAME", nullable = false, length = 300)
    private String subjectName;

    @Enumerated(EnumType.STRING)
    @Column(name = "SUBJECT_TYPE", nullable = false, length = 20)
    private SubjectType subjectType;

    /** The listed name or alias that scored highest against the subject. */
    @Column(name = "MATCHED_NAME", nullable = false, length = 300)
    private String matchedName;

    @Column(name = "MATCH_SCORE", nullable = false)
    private int matchScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "LIST_SOURCE", nullable = false, length = 30)
    private ListSource listSource;

    @Convert(converter = DelimitedListConverter.class)
    @Column(name = "PROGRAMS", length = 400)
    @Builder.Default
    private List<String> programs = new ArrayList<>();
}
