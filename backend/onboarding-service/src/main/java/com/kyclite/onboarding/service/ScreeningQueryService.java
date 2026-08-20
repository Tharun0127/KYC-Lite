package com.kyclite.onboarding.service;

import com.kyclite.common.dto.ScreeningHitDto;
import com.kyclite.common.dto.ScreeningResponse;
import com.kyclite.common.error.ErrorCode;
import com.kyclite.common.error.NotFoundException;
import com.kyclite.onboarding.domain.ScreeningHit;
import com.kyclite.onboarding.domain.ScreeningResult;
import com.kyclite.onboarding.mapper.ApplicationMapper;
import com.kyclite.onboarding.repository.ScreeningResultRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The case file's view of screening: storing what the engine returned, and answering
 * the two questions approval depends on.
 *
 * <p>Both counts span every run on the application rather than only the latest. A
 * confirmed match found three screens ago still blocks the case, and a hit left pending
 * on a superseded run is still unfinished work.
 */
@Service
public class ScreeningQueryService {

    private final ScreeningResultRepository results;

    public ScreeningQueryService(ScreeningResultRepository results) {
        this.results = results;
    }

    /** Copies a screening response onto the case file, hits and all. */
    @Transactional
    public ScreeningResult record(UUID applicationId, ScreeningResponse response) {
        // The application id comes from the caller, not from the response: the case file
        // must not depend on a remote service echoing an identifier back correctly.
        ScreeningResult result = ScreeningResult.builder()
                .id(response.resultId())
                .applicationId(applicationId)
                .subjectName(response.subjectName())
                // The run is named after the applicant entity; individual subjects are
                // identified on their own hits.
                .subjectType(com.kyclite.common.enums.SubjectType.ENTITY)
                .overallDecision(response.overallDecision())
                .screenedAt(response.screenedAt())
                .build();

        for (ScreeningHitDto hit : response.hits()) {
            result.addHit(ScreeningHit.builder()
                    .id(UUID.randomUUID())
                    .watchlistEntryId(hit.watchlistEntryId())
                    .sourceUid(hit.sourceUid())
                    .subjectName(hit.subjectName())
                    .subjectType(hit.subjectType())
                    .matchedName(hit.matchedName())
                    .matchScore(hit.matchScore())
                    .listSource(hit.listSource())
                    .programs(joinPrograms(hit.programs()))
                    .build());
        }
        return results.save(result);
    }

    @Transactional(readOnly = true)
    public List<ScreeningResult> findForApplication(UUID applicationId) {
        return results.findByApplicationIdOrderByScreenedAtDesc(applicationId);
    }

    @Transactional(readOnly = true)
    public int countPendingHits(UUID applicationId) {
        return results.countPendingHits(applicationId);
    }

    @Transactional(readOnly = true)
    public int countTrueMatchHits(UUID applicationId) {
        return results.countTrueMatchHits(applicationId);
    }

    /**
     * Looks up a hit scoped to its application, so a hit id from another case cannot be
     * dispositioned by guessing a URL.
     */
    @Transactional(readOnly = true)
    public ScreeningHit requireHit(UUID applicationId, UUID hitId) {
        return results.findHitOnApplication(applicationId, hitId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.HIT_NOT_FOUND, hitId));
    }

    private String joinPrograms(List<String> programs) {
        return programs == null || programs.isEmpty()
                ? null
                : String.join(ApplicationMapper.PROGRAM_DELIMITER, programs);
    }
}
