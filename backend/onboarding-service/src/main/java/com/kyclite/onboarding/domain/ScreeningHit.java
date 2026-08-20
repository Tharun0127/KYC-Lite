package com.kyclite.onboarding.domain;

import com.kyclite.common.enums.HitDisposition;
import com.kyclite.common.enums.ListSource;
import com.kyclite.common.enums.SubjectType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * A candidate sanctions match sitting on the case file, awaiting or carrying an
 * analyst verdict.
 *
 * <p>A hit dispositioned TRUE_MATCH permanently blocks approval. That is a one-way
 * door on purpose: reversing a confirmed sanctions match is a compliance decision that
 * belongs outside this system, not a button in the review screen.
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

    @Column(name = "MATCHED_NAME", nullable = false, length = 300)
    private String matchedName;

    @Column(name = "MATCH_SCORE", nullable = false)
    private int matchScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "LIST_SOURCE", nullable = false, length = 30)
    private ListSource listSource;

    @Column(name = "PROGRAMS", length = 400)
    private String programs;

    @Enumerated(EnumType.STRING)
    @Column(name = "DISPOSITION", nullable = false, length = 20)
    @Builder.Default
    private HitDisposition disposition = HitDisposition.PENDING;

    @Column(name = "DISPOSITIONED_BY", length = 64)
    private String dispositionedBy;

    @Column(name = "DISPOSITION_COMMENT", length = 1000)
    private String dispositionComment;

    @Column(name = "DISPOSITIONED_AT")
    private Instant dispositionedAt;

    public boolean isPending() {
        return disposition == HitDisposition.PENDING;
    }

    public boolean isTrueMatch() {
        return disposition == HitDisposition.TRUE_MATCH;
    }

    /** Records an analyst verdict together with who took it and why. */
    public void disposition(HitDisposition verdict, String actorId, String comment) {
        this.disposition = verdict;
        this.dispositionedBy = actorId;
        this.dispositionComment = comment;
        this.dispositionedAt = Instant.now();
    }
}
