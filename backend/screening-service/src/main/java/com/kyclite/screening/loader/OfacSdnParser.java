package com.kyclite.screening.loader;

import com.kyclite.common.enums.ListSource;
import com.kyclite.common.enums.SubjectType;
import com.kyclite.screening.domain.WatchlistEntry;
import com.opencsv.CSVReader;
import com.opencsv.exceptions.CsvValidationException;
import java.io.IOException;
import java.io.Reader;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Reads OFAC's published SDN.CSV layout.
 *
 * <p>The file has no header row and twelve fixed columns, of which four matter here:
 *
 * <pre>
 * 0 ent_num  1 SDN_Name  2 SDN_Type  3 Program  4 Title  5 Call_Sign
 * 6 Vess_type  7 Tonnage  8 GRT  9 Vess_flag  10 Vess_owner  11 Remarks
 * </pre>
 *
 * <p>OFAC writes the literal string {@code -0-} where a field is absent, and publishes
 * aliases in a separate ALT.CSV, so entries loaded from the live feed carry no aliases.
 * The bundled sample does, which is why the two files have different parsers.
 */
@Component
public class OfacSdnParser {

    private static final String NULL_TOKEN = "-0-";

    private static final int COL_ENT_NUM = 0;
    private static final int COL_NAME = 1;
    private static final int COL_TYPE = 2;
    private static final int COL_PROGRAM = 3;
    private static final int COL_REMARKS = 11;
    private static final int MIN_COLUMNS = 4;

    public List<WatchlistEntry> parse(Reader reader) throws IOException {
        Instant loadedAt = Instant.now();
        List<WatchlistEntry> entries = new ArrayList<>();

        try (CSVReader csv = new CSVReader(reader)) {
            String[] row;
            while ((row = csv.readNext()) != null) {
                if (row.length < MIN_COLUMNS) {
                    continue;
                }
                String name = clean(row[COL_NAME]);
                String uid = clean(row[COL_ENT_NUM]);
                if (name.isEmpty() || uid.isEmpty()) {
                    continue;
                }
                entries.add(WatchlistEntry.builder()
                        .id(UUID.randomUUID())
                        .sourceList(ListSource.OFAC_SDN)
                        .sourceUid(uid)
                        .primaryName(truncate(name, 300))
                        .subjectType(subjectType(clean(row[COL_TYPE])))
                        .programs(programs(clean(row[COL_PROGRAM])))
                        .countries(List.of())
                        .aliases(List.of())
                        .remarks(row.length > COL_REMARKS ? truncateOrNull(clean(row[COL_REMARKS])) : null)
                        .loadedAt(loadedAt)
                        .build());
            }
        } catch (CsvValidationException e) {
            throw new IOException("Malformed OFAC SDN CSV", e);
        }
        return entries;
    }

    /** OFAC marks natural persons as "individual"; everything else is a legal entity. */
    private SubjectType subjectType(String sdnType) {
        return "individual".equalsIgnoreCase(sdnType) ? SubjectType.INDIVIDUAL : SubjectType.ENTITY;
    }

    /** A row can sit on several programmes, separated by a semicolon. */
    private List<String> programs(String raw) {
        if (raw.isEmpty()) {
            return List.of();
        }
        return Arrays.stream(raw.split(";"))
                .map(String::trim)
                .filter(part -> !part.isEmpty())
                .toList();
    }

    private String clean(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        return NULL_TOKEN.equals(trimmed) ? "" : trimmed;
    }

    private String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }

    private String truncateOrNull(String value) {
        return value.isEmpty() ? null : truncate(value, 2000);
    }
}
