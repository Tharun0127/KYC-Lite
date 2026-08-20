package com.kyclite.screening.service;

import com.kyclite.common.dto.ScreeningHitDto;
import com.kyclite.common.dto.ScreeningRequest;
import com.kyclite.common.dto.ScreeningResponse;
import com.kyclite.common.dto.ScreeningSubjectDto;
import com.kyclite.common.enums.OverallDecision;
import com.kyclite.common.enums.SubjectType;
import com.kyclite.common.error.ErrorCode;
import com.kyclite.common.error.NotFoundException;
import com.kyclite.screening.config.ScreeningProperties;
import com.kyclite.screening.domain.ScreeningHit;
import com.kyclite.screening.domain.ScreeningResult;
import com.kyclite.screening.index.IndexedEntry;
import com.kyclite.screening.index.WatchlistIndex;
import com.kyclite.screening.match.NameNormalizer;
import com.kyclite.screening.match.NameSimilarity;
import com.kyclite.screening.repository.ScreeningResultRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Screens an application's names against the sanctions index and records the run.
 *
 * <p>One request covers the applicant entity and every beneficial owner, so a case
 * produces a single auditable result rather than one per name. That matters when a
 * checker later has to show which list version cleared the structure.
 */
@Service
@Slf4j
public class ScreeningService {

    private final WatchlistIndex index;
    private final NameNormalizer normalizer;
    private final NameSimilarity similarity;
    private final ScreeningResultRepository results;
    private final ScreeningProperties properties;

    public ScreeningService(WatchlistIndex index,
                            NameNormalizer normalizer,
                            NameSimilarity similarity,
                            ScreeningResultRepository results,
                            ScreeningProperties properties) {
        this.index = index;
        this.normalizer = normalizer;
        this.similarity = similarity;
        this.results = results;
        this.properties = properties;
    }

    @Transactional
    public ScreeningResponse screen(ScreeningRequest request) {
        long startedAt = System.nanoTime();

        List<ScreeningHit> hits = new ArrayList<>();
        for (ScreeningSubjectDto subject : request.subjects()) {
            hits.addAll(matchSubject(subject));
        }
        hits.sort(Comparator.comparingInt(ScreeningHit::getMatchScore).reversed());

        ScreeningSubjectDto principal = principalSubject(request);
        ScreeningResult result = ScreeningResult.builder()
                .id(UUID.randomUUID())
                .applicationId(request.applicationId())
                .subjectName(principal.name())
                .subjectType(principal.subjectType())
                .overallDecision(decide(hits))
                .subjectCount(request.subjects().size())
                .screenedAt(Instant.now())
                .build();
        hits.forEach(result::addHit);
        results.save(result);

        log.info("Screened application {} over {} subject(s) against {} entries: {} hit(s), decision {}, {} ms",
                request.applicationId(), request.subjects().size(), index.size(), hits.size(),
                result.getOverallDecision(), (System.nanoTime() - startedAt) / 1_000_000);

        return toResponse(result);
    }

    @Transactional(readOnly = true)
    public ScreeningResponse findResult(UUID resultId) {
        return results.findWithHitsById(resultId)
                .map(this::toResponse)
                .orElseThrow(() -> new NotFoundException(ErrorCode.SCREENING_RESULT_NOT_FOUND, resultId));
    }

    @Transactional(readOnly = true)
    public Page<ScreeningResponse> findResultsForApplication(UUID applicationId, Pageable pageable) {
        return results.findByApplicationIdOrderByScreenedAtDesc(applicationId, pageable)
                .map(this::toResponse);
    }

    /**
     * Scores one name against every blocked candidate.
     *
     * <p>Subject type is a hard filter rather than a scoring input: a corporate applicant
     * is never a match for a natural-person listing, and letting those through is the
     * single largest source of false positives in a name-only engine.
     */
    private List<ScreeningHit> matchSubject(ScreeningSubjectDto subject) {
        String query = normalizer.normalize(subject.name());
        if (query.isEmpty()) {
            return List.of();
        }

        List<ScreeningHit> hits = new ArrayList<>();
        for (IndexedEntry candidate : index.candidates(query)) {
            if (candidate.subjectType() != subject.subjectType()) {
                continue;
            }
            BestMatch best = bestMatch(query, candidate);
            if (best.score() < properties.discardBelow()) {
                continue;
            }
            hits.add(ScreeningHit.builder()
                    .id(UUID.randomUUID())
                    .watchlistEntryId(candidate.id())
                    .sourceUid(candidate.sourceUid())
                    .subjectName(subject.name())
                    .subjectType(subject.subjectType())
                    .matchedName(best.displayName())
                    .matchScore(best.score())
                    .listSource(candidate.listSource())
                    .programs(candidate.programs())
                    .build());
        }
        return hits;
    }

    /** The strongest of the primary name and every alias. */
    private BestMatch bestMatch(String query, IndexedEntry candidate) {
        int bestScore = -1;
        String bestName = candidate.displayNames().getFirst();
        for (int i = 0; i < candidate.names().size(); i++) {
            int score = similarity.score(query, candidate.names().get(i));
            if (score > bestScore) {
                bestScore = score;
                bestName = candidate.displayNames().get(i);
            }
        }
        return new BestMatch(bestScore, bestName);
    }

    private OverallDecision decide(List<ScreeningHit> hits) {
        if (hits.isEmpty()) {
            return OverallDecision.CLEAR;
        }
        boolean confirmed = hits.stream().anyMatch(hit -> hit.getMatchScore() >= properties.confirmedAt());
        return confirmed ? OverallDecision.CONFIRMED_MATCH : OverallDecision.POTENTIAL_MATCH;
    }

    /** The applicant entity names the run; if none was sent, the first subject does. */
    private ScreeningSubjectDto principalSubject(ScreeningRequest request) {
        return request.subjects().stream()
                .filter(subject -> subject.subjectType() == SubjectType.ENTITY)
                .findFirst()
                .orElseGet(() -> request.subjects().getFirst());
    }

    private ScreeningResponse toResponse(ScreeningResult result) {
        List<ScreeningHitDto> hits = result.getHits().stream()
                .map(hit -> new ScreeningHitDto(
                        hit.getWatchlistEntryId(),
                        hit.getSubjectName(),
                        hit.getSubjectType(),
                        hit.getMatchedName(),
                        hit.getMatchScore(),
                        hit.getListSource(),
                        hit.getPrograms(),
                        hit.getSourceUid()))
                .toList();
        return new ScreeningResponse(
                result.getId(),
                result.getApplicationId(),
                result.getSubjectName(),
                result.getOverallDecision(),
                result.getScreenedAt(),
                hits);
    }

    private record BestMatch(int score, String displayName) {
    }
}
