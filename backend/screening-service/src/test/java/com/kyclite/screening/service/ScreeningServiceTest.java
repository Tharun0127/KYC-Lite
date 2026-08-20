package com.kyclite.screening.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.kyclite.common.dto.ScreeningRequest;
import com.kyclite.common.dto.ScreeningResponse;
import com.kyclite.common.dto.ScreeningSubjectDto;
import com.kyclite.common.enums.OverallDecision;
import com.kyclite.common.enums.SubjectType;
import com.kyclite.common.error.NotFoundException;
import com.kyclite.screening.WatchlistFixtures;
import com.kyclite.screening.config.ScreeningProperties;
import com.kyclite.screening.domain.ScreeningResult;
import com.kyclite.screening.index.WatchlistIndex;
import com.kyclite.screening.match.NameNormalizer;
import com.kyclite.screening.match.NameSimilarity;
import com.kyclite.screening.repository.ScreeningResultRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ScreeningServiceTest {

    private static final UUID APPLICATION_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Mock
    private ScreeningResultRepository results;

    private WatchlistIndex index;
    private ScreeningService service;

    @BeforeEach
    void setUp() {
        NameNormalizer normalizer = new NameNormalizer();
        index = new WatchlistIndex(normalizer);
        ScreeningProperties properties = new ScreeningProperties(85, 95, null, null, null);
        service = new ScreeningService(index, normalizer, new NameSimilarity(), results, properties);

        index.rebuild(List.of(
                WatchlistFixtures.entity("900001", "Orion Maritime Logistics Limited",
                        "OML Shipping", "Orion Marine Logistics"),
                WatchlistFixtures.individual("900003", "Dmitri Semyonovich Volkov", "Dmitry Volkov"),
                WatchlistFixtures.entity("900099", "Sunrise Organic Farms Limited")));
    }

    @Test
    @DisplayName("an exact name after normalisation is a confirmed match")
    void exactNameProducesConfirmedMatch() {
        ScreeningResponse response = screen(subject("Orion Maritime Logistics Ltd", SubjectType.ENTITY));

        assertThat(response.overallDecision()).isEqualTo(OverallDecision.CONFIRMED_MATCH);
        assertThat(response.hits()).hasSize(1);
        assertThat(response.hits().getFirst().matchScore()).isEqualTo(100);
        assertThat(response.hits().getFirst().sourceUid()).isEqualTo("900001");
    }

    @Test
    @DisplayName("a name matched only through an alias is still reported")
    void aliasMatchIsReported() {
        ScreeningResponse response = screen(subject("OML Shipping Co", SubjectType.ENTITY));

        assertThat(response.hits()).hasSize(1);
        assertThat(response.hits().getFirst().matchedName()).isEqualTo("OML Shipping");
    }

    @Test
    @DisplayName("a clean name returns CLEAR with no hits")
    void unrelatedNameIsClear() {
        ScreeningResponse response = screen(subject("Kestrel Software Studio Limited", SubjectType.ENTITY));

        assertThat(response.overallDecision()).isEqualTo(OverallDecision.CLEAR);
        assertThat(response.hits()).isEmpty();
    }

    @Test
    @DisplayName("a corporate applicant is never matched against a natural-person listing")
    void subjectTypeIsAHardFilter() {
        ScreeningResponse asEntity = screen(subject("Dmitri Semyonovich Volkov", SubjectType.ENTITY));
        ScreeningResponse asIndividual = screen(subject("Dmitri Semyonovich Volkov", SubjectType.INDIVIDUAL));

        assertThat(asEntity.hits()).isEmpty();
        assertThat(asIndividual.hits()).hasSize(1);
    }

    @Test
    @DisplayName("hits for the entity and every beneficial owner land on one result")
    void screensEverySubjectIntoASingleResult() {
        ScreeningResponse response = screen(
                subject("Orion Maritime Logistics Ltd", SubjectType.ENTITY),
                subject("Dmitry Volkov", SubjectType.INDIVIDUAL),
                subject("Jane Marie Fletcher", SubjectType.INDIVIDUAL));

        assertThat(response.hits()).hasSize(2);
        assertThat(response.hits()).extracting(com.kyclite.common.dto.ScreeningHitDto::subjectName)
                .containsExactlyInAnyOrder("Orion Maritime Logistics Ltd", "Dmitry Volkov");
        assertThat(response.subjectName()).isEqualTo("Orion Maritime Logistics Ltd");
    }

    @Test
    void ordersHitsByDescendingScore() {
        ScreeningResponse response = screen(
                subject("Orion Marine Logistic", SubjectType.ENTITY),
                subject("Dmitri Semyonovich Volkov", SubjectType.INDIVIDUAL));

        assertThat(response.hits()).hasSize(2);
        assertThat(response.hits().get(0).matchScore())
                .isGreaterThanOrEqualTo(response.hits().get(1).matchScore());
    }

    @Test
    @DisplayName("the confirmed-at threshold is what separates POTENTIAL_MATCH from CONFIRMED_MATCH")
    void confirmedThresholdDrivesTheOverallDecision() {
        ScreeningProperties strict = new ScreeningProperties(85, 101, null, null, null);
        ScreeningService strictService = new ScreeningService(
                index, new NameNormalizer(), new NameSimilarity(), results, strict);
        when(results.save(any(ScreeningResult.class))).thenAnswer(call -> call.getArgument(0));

        ScreeningResponse response = strictService.screen(new ScreeningRequest(
                APPLICATION_ID, List.of(subject("Orion Maritime Logistics Ltd", SubjectType.ENTITY))));

        assertThat(response.overallDecision()).isEqualTo(OverallDecision.POTENTIAL_MATCH);
    }

    @Test
    @DisplayName("a subject whose name normalises to nothing is skipped, not screened against everything")
    void skipsSubjectsThatNormaliseToNothing() {
        ScreeningResponse response = screen(subject("!!!", SubjectType.ENTITY));

        assertThat(response.hits()).isEmpty();
        assertThat(response.overallDecision()).isEqualTo(OverallDecision.CLEAR);
    }

    @Test
    @DisplayName("when no entity subject is supplied the first subject names the run")
    void fallsBackToTheFirstSubjectForTheResultName() {
        ScreeningResponse response = screen(subject("Dmitry Volkov", SubjectType.INDIVIDUAL));

        assertThat(response.subjectName()).isEqualTo("Dmitry Volkov");
    }

    @Test
    void reportsAMissingResultAsNotFound() {
        UUID missing = UUID.randomUUID();
        when(results.findWithHitsById(missing)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findResult(missing))
                .isInstanceOf(NotFoundException.class)
                .hasMessageContaining(missing.toString());
    }

    private ScreeningResponse screen(ScreeningSubjectDto... subjects) {
        when(results.save(any(ScreeningResult.class))).thenAnswer(call -> call.getArgument(0));
        return service.screen(new ScreeningRequest(APPLICATION_ID, List.of(subjects)));
    }

    private ScreeningSubjectDto subject(String name, SubjectType type) {
        return new ScreeningSubjectDto(name, type);
    }
}
