package com.kyclite.screening.match;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class NameNormalizerTest {

    private final NameNormalizer normalizer = new NameNormalizer();

    @ParameterizedTest(name = "\"{0}\" normalises to \"{1}\"")
    @CsvSource({
            "'Banque Générale S.A.',        'BANQUE GENERALE'",
            "'  Orion   Maritime  Ltd  ',   'ORION MARITIME'",
            "'Zagros Precision Tools Co.',  'ZAGROS PRECISION TOOLS'",
            "'Volkov Petrochemical PVT LTD','VOLKOV PETROCHEMICAL'",
            "'ACME (Holdings) B.V.',        'ACME HOLDINGS'",
            "'Müller & Söhne GmbH',         'MULLER SOHNE'",
            "'Al-Faris Trading L.L.C.',     'AL FARIS TRADING'",
            "'Nordström Shipping N.V.',     'NORDSTROM SHIPPING'",
    })
    void normalisesRealWorldNameVariants(String raw, String expected) {
        assertThat(normalizer.normalize(raw)).isEqualTo(expected);
    }

    @Test
    @DisplayName("strips stacked corporate suffixes but never the last surviving token")
    void stripsStackedSuffixesWithoutEmptyingTheName() {
        assertThat(normalizer.normalize("Meridian Trading Corporation LLC")).isEqualTo("MERIDIAN TRADING");
        assertThat(normalizer.normalize("Co")).isEqualTo("CO");
        assertThat(normalizer.normalize("Ltd")).isEqualTo("LTD");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "!!!", "..."})
    void yieldsAnEmptyResultForNamesCarryingNoLettersOrDigits(String raw) {
        assertThat(normalizer.normalize(raw)).isEmpty();
    }

    @Test
    void treatsANullNameAsEmptyRatherThanFailing() {
        assertThat(normalizer.normalize(null)).isEmpty();
    }

    @Test
    void tokenizesOnSingleSpaces() {
        assertThat(normalizer.tokenize(normalizer.normalize("Orion Maritime Logistics Limited")))
                .containsExactly("ORION", "MARITIME", "LOGISTICS");
        assertThat(normalizer.tokenize("")).isEqualTo(List.of());
    }

    @Test
    @DisplayName("collapses a listed spelling and a client spelling onto the same key")
    void collapsesListedAndClientSpellingsOntoOneForm() {
        assertThat(normalizer.normalize("Orion Maritime Logistics Limited"))
                .isEqualTo(normalizer.normalize("ORION MARITIME LOGISTICS LTD."));
    }
}
