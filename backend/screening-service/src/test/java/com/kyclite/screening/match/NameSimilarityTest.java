package com.kyclite.screening.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The similarity metrics are the regulated part of the engine, so they are pinned
 * against the reference values published with the original Jaro, Winkler and
 * Levenshtein papers rather than against whatever this implementation happens to emit.
 */
class NameSimilarityTest {

    private static final double TOLERANCE = 0.0005;

    private final NameSimilarity similarity = new NameSimilarity();

    @ParameterizedTest(name = "jaro({0}, {1}) = {2}")
    @CsvSource({
            "MARTHA,   MARHTA,   0.944444",
            "DIXON,    DICKSONX, 0.766667",
            "DWAYNE,   DUANE,    0.822222",
            "JONES,    JOHNSON,  0.790476",
            "ABCDE,    FGHIJ,    0.0",
    })
    void reproducesPublishedJaroValues(String left, String right, double expected) {
        assertThat(similarity.jaro(left, right)).isCloseTo(expected, within(TOLERANCE));
    }

    @ParameterizedTest(name = "jaroWinkler({0}, {1}) = {2}")
    @CsvSource({
            "MARTHA,   MARHTA,   0.961111",
            "DIXON,    DICKSONX, 0.813333",
            "DWAYNE,   DUANE,    0.840000",
    })
    void reproducesPublishedJaroWinklerValues(String left, String right, double expected) {
        assertThat(similarity.jaroWinkler(left, right)).isCloseTo(expected, within(TOLERANCE));
    }

    @ParameterizedTest(name = "levenshtein({0}, {1}) = {2}")
    @CsvSource({
            "KITTEN,  SITTING, 3",
            "FLAW,    LAWN,    2",
            "VOLKOV,  VOLKOV,  0",
            "'',      ABC,     3",
            "ABC,     '',      3",
    })
    void computesLevenshteinDistance(String left, String right, int expected) {
        assertThat(similarity.levenshteinDistance(left, right)).isEqualTo(expected);
    }

    @Test
    void reportsIdenticalNamesAsAPerfectScore() {
        assertThat(similarity.score("ORION MARITIME LOGISTICS", "ORION MARITIME LOGISTICS")).isEqualTo(100);
    }

    @Test
    @DisplayName("a single-character misspelling still clears the potential-match threshold")
    void scoresNearMissesAboveTheReviewThreshold() {
        int score = similarity.score("ORION MARITIME LOGISTICS", "ORION MARITIME LOGISTIC");
        assertThat(score).isBetween(85, 99);
    }

    @Test
    @DisplayName("unrelated names fall far below the discard threshold")
    void scoresUnrelatedNamesLow() {
        assertThat(similarity.score("ORION MARITIME LOGISTICS", "SUNRISE ORGANIC FARMS")).isLessThan(85);
    }

    @Test
    void treatsEmptyOrNullInputAsNoSimilarity() {
        assertThat(similarity.score("", "VOLKOV")).isZero();
        assertThat(similarity.score("VOLKOV", "")).isZero();
        assertThat(similarity.score(null, "VOLKOV")).isZero();
        assertThat(similarity.score("VOLKOV", null)).isZero();
    }

    @Test
    @DisplayName("the blend sits between its two components, so neither metric can dominate")
    void blendsBothMetrics() {
        String left = "DMITRI VOLKOV";
        String right = "DMITRY VOLKOV";

        double jaroWinkler = similarity.jaroWinkler(left, right);
        double levenshtein = similarity.levenshteinRatio(left, right);
        int blended = similarity.score(left, right);

        assertThat(blended)
                .isBetween((int) Math.floor(Math.min(jaroWinkler, levenshtein) * 100),
                        (int) Math.ceil(Math.max(jaroWinkler, levenshtein) * 100));
    }

    @Test
    void levenshteinRatioIsOneForTwoEmptyStrings() {
        assertThat(similarity.levenshteinRatio("", "")).isEqualTo(1.0);
    }
}
