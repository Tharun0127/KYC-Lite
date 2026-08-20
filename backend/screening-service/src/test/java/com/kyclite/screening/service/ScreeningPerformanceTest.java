package com.kyclite.screening.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.kyclite.common.dto.ScreeningRequest;
import com.kyclite.common.dto.ScreeningSubjectDto;
import com.kyclite.common.enums.SubjectType;
import com.kyclite.screening.WatchlistFixtures;
import com.kyclite.screening.config.ScreeningProperties;
import com.kyclite.screening.domain.ScreeningResult;
import com.kyclite.screening.domain.WatchlistEntry;
import com.kyclite.screening.index.WatchlistIndex;
import com.kyclite.screening.match.NameNormalizer;
import com.kyclite.screening.match.NameSimilarity;
import com.kyclite.screening.repository.ScreeningResultRepository;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Guards the response-time budget for a realistic list size.
 *
 * <p>This is the test that keeps the blocking index honest: remove it and screening
 * degrades to a full scan per subject, which still passes every correctness test but
 * misses the two-second budget once the list reaches production size.
 */
@ExtendWith(MockitoExtension.class)
@Tag("performance")
class ScreeningPerformanceTest {

    private static final int LIST_SIZE = 10_000;
    private static final Duration BUDGET = Duration.ofSeconds(2);

    private static List<WatchlistEntry> entries;

    @Mock
    private ScreeningResultRepository results;

    @BeforeAll
    static void buildList() {
        entries = WatchlistFixtures.syntheticList(LIST_SIZE);
    }

    @Test
    @DisplayName("a full case screens against 10,000 entries inside the two-second budget")
    void screensATenThousandEntryListWithinBudget() {
        NameNormalizer normalizer = new NameNormalizer();
        WatchlistIndex index = new WatchlistIndex(normalizer);
        index.rebuild(entries);
        assertThat(index.size()).isEqualTo(LIST_SIZE);

        ScreeningService service = new ScreeningService(
                index, normalizer, new NameSimilarity(), results,
                new ScreeningProperties(85, 95, null, null, null));
        when(results.save(any(ScreeningResult.class))).thenAnswer(call -> call.getArgument(0));

        // An entity plus twelve beneficial owners is a heavy but ordinary corporate case.
        List<ScreeningSubjectDto> subjects = new ArrayList<>();
        subjects.add(new ScreeningSubjectDto("Zephyr Logistics 9999 Limited", SubjectType.ENTITY));
        for (int i = 0; i < 12; i++) {
            subjects.add(new ScreeningSubjectDto("Beneficial Owner Number " + i, SubjectType.INDIVIDUAL));
        }
        ScreeningRequest request = new ScreeningRequest(UUID.randomUUID(), subjects);

        // One untimed pass so JIT warm-up is not charged to the budget.
        service.screen(request);

        long startedAt = System.nanoTime();
        service.screen(request);
        Duration elapsed = Duration.ofNanos(System.nanoTime() - startedAt);

        assertThat(elapsed)
                .describedAs("screening %d subjects against %d entries", subjects.size(), LIST_SIZE)
                .isLessThan(BUDGET);
    }

    @Test
    @DisplayName("blocking keeps the candidate set to a small fraction of the list")
    void blockingReducesTheCandidateSet() {
        NameNormalizer normalizer = new NameNormalizer();
        WatchlistIndex index = new WatchlistIndex(normalizer);
        index.rebuild(entries);

        int candidates = index.candidates(normalizer.normalize("Zephyr Logistics 9999 Limited")).size();

        assertThat(candidates).isPositive().isLessThan(LIST_SIZE / 2);
    }
}
