package com.kyclite.screening.loader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kyclite.common.enums.ListSource;
import com.kyclite.common.enums.SubjectType;
import com.kyclite.screening.domain.WatchlistEntry;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class WatchlistParserTest {

    private final SampleWatchlistCsvParser sampleParser = new SampleWatchlistCsvParser();
    private final OfacSdnParser ofacParser = new OfacSdnParser();

    @Test
    @DisplayName("the bundled sample parses into at least the 500 promised entries")
    void parsesTheBundledSample() throws IOException {
        try (Reader reader = new InputStreamReader(
                getClass().getResourceAsStream("/watchlist/ofac-sdn-sample.csv"), StandardCharsets.UTF_8)) {
            List<WatchlistEntry> entries = sampleParser.parse(reader);

            assertThat(entries).hasSize(500);
            assertThat(entries).allSatisfy(entry -> {
                assertThat(entry.getPrimaryName()).isNotBlank();
                assertThat(entry.getSourceUid()).isNotBlank();
                assertThat(entry.getSubjectType()).isNotNull();
                assertThat(entry.getSourceList()).isNotNull();
            });
        }
    }

    @Test
    @DisplayName("the pinned rows the demo seed screens against are present and intact")
    void keepsThePinnedDemoRows() throws IOException {
        try (Reader reader = new InputStreamReader(
                getClass().getResourceAsStream("/watchlist/ofac-sdn-sample.csv"), StandardCharsets.UTF_8)) {
            List<WatchlistEntry> entries = sampleParser.parse(reader);

            WatchlistEntry orion = entries.stream()
                    .filter(entry -> "900001".equals(entry.getSourceUid()))
                    .findFirst()
                    .orElseThrow();

            assertThat(orion.getPrimaryName()).isEqualTo("Orion Maritime Logistics Limited");
            assertThat(orion.getSubjectType()).isEqualTo(SubjectType.ENTITY);
            assertThat(orion.getAliases()).contains("OML Shipping");
            assertThat(orion.getPrograms()).contains("RUSSIA-EO14024");
        }
    }

    @Test
    void parsesPipeDelimitedCollections() throws IOException {
        String csv = """
                source_list,source_uid,primary_name,subject_type,aliases,countries,programs,remarks
                UN_CONSOLIDATED,UN-1,Zagros Precision Tools Company,ENTITY,ZPT Co|Zagros Tools,IR|TR,UN-1267|NPWMD,Procurement network
                """;

        List<WatchlistEntry> entries = sampleParser.parse(new StringReader(csv));

        assertThat(entries).hasSize(1);
        WatchlistEntry entry = entries.getFirst();
        assertThat(entry.getSourceList()).isEqualTo(ListSource.UN_CONSOLIDATED);
        assertThat(entry.getAliases()).containsExactly("ZPT Co", "Zagros Tools");
        assertThat(entry.getCountries()).containsExactly("IR", "TR");
        assertThat(entry.getPrograms()).containsExactly("UN-1267", "NPWMD");
        assertThat(entry.getRemarks()).isEqualTo("Procurement network");
    }

    @Test
    @DisplayName("a row with no name is skipped rather than persisted as a blank listing")
    void skipsRowsWithoutAName() throws IOException {
        String csv = """
                source_list,source_uid,primary_name,subject_type,aliases,countries,programs,remarks
                OFAC_SDN,1,,ENTITY,,,,
                OFAC_SDN,2,Real Entity Limited,ENTITY,,,,
                """;

        assertThat(sampleParser.parse(new StringReader(csv))).hasSize(1);
    }

    @Test
    @DisplayName("OFAC's own layout parses, including its -0- null marker")
    void parsesOfacSdnLayout() throws IOException {
        String csv = """
                900001,"ORION MARITIME LOGISTICS LIMITED",-0-,"UKRAINE-EO13662; RUSSIA-EO14024",-0-,-0-,-0-,-0-,-0-,-0-,-0-,"Linked To: VOLKOV GROUP."
                900003,"VOLKOV, Dmitri Semyonovich",individual,"RUSSIA-EO14024",-0-,-0-,-0-,-0-,-0-,-0-,-0-,-0-
                """;

        List<WatchlistEntry> entries = ofacParser.parse(new StringReader(csv));

        assertThat(entries).hasSize(2);
        assertThat(entries.get(0).getSubjectType()).isEqualTo(SubjectType.ENTITY);
        assertThat(entries.get(0).getPrograms()).containsExactly("UKRAINE-EO13662", "RUSSIA-EO14024");
        assertThat(entries.get(0).getRemarks()).isEqualTo("Linked To: VOLKOV GROUP.");
        assertThat(entries.get(1).getSubjectType()).isEqualTo(SubjectType.INDIVIDUAL);
        assertThat(entries.get(1).getRemarks()).isNull();
        assertThat(entries.get(1).getAliases()).isEmpty();
    }

    @Test
    void skipsTruncatedOfacRows() throws IOException {
        String csv = """
                900001,"ORION MARITIME LOGISTICS LIMITED"
                900002,"VOLKOV PETROCHEMICAL TRADING LLC",-0-,"RUSSIA-EO14024"
                """;

        assertThat(ofacParser.parse(new StringReader(csv))).hasSize(1);
    }

    @Test
    @DisplayName("a row whose column count disagrees with the header is a load failure, not a silent skip")
    void reportsMalformedCsvAsAnIoFailure() {
        String malformed = """
                source_list,source_uid,primary_name,subject_type,aliases,countries,programs,remarks
                OFAC_SDN,1,Short Row Limited
                """;

        assertThatThrownBy(() -> sampleParser.parse(new StringReader(malformed)))
                .isInstanceOf(IOException.class);
    }
}
