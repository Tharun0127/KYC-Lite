package com.kyclite.screening.domain;

import com.kyclite.common.enums.OverallDecision;
import com.kyclite.common.enums.SubjectType;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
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

/**
 * The engine's record of one screening run, kept so that a past decision can be
 * reproduced even after the watchlist has been refreshed underneath it.
 */
@Entity
@Table(name = "SCREENING_RESULT")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ScreeningResult {

    @Id
    @Column(name = "ID", nullable = false)
    private UUID id;

    @Column(name = "APPLICATION_ID", nullable = false)
    private UUID applicationId;

    /** The applicant entity name; individual subjects are identified on each hit. */
    @Column(name = "SUBJECT_NAME", nullable = false, length = 300)
    private String subjectName;

    @Enumerated(EnumType.STRING)
    @Column(name = "SUBJECT_TYPE", nullable = false, length = 20)
    private SubjectType subjectType;

    @Enumerated(EnumType.STRING)
    @Column(name = "OVERALL_DECISION", nullable = false, length = 20)
    private OverallDecision overallDecision;

    /** How many names this run covered, for the "we screened the whole structure" story. */
    @Column(name = "SUBJECT_COUNT", nullable = false)
    private int subjectCount;

    @Column(name = "SCREENED_AT", nullable = false)
    private Instant screenedAt;

    @OneToMany(mappedBy = "result", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("matchScore DESC")
    @Builder.Default
    private List<ScreeningHit> hits = new ArrayList<>();

    public void addHit(ScreeningHit hit) {
        hit.setResult(this);
        hits.add(hit);
    }
}
