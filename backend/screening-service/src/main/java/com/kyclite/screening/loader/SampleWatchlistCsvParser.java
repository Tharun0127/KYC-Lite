package com.kyclite.screening.loader;

import com.kyclite.common.enums.ListSource;
import com.kyclite.common.enums.SubjectType;
import com.opencsv.CSVReaderHeaderAware;
import com.opencsv.exceptions.CsvValidationException;
import com.kyclite.screening.domain.WatchlistEntry;
import java.io.IOException;
import java.io.Reader;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Reads the bundled offline sample list.
 *
 * <p>The sample uses a richer layout than OFAC's own SDN.CSV because that file carries
 * no aliases - they live in a separate ALT.CSV - and alias matching is the behaviour
 * this project needs to demonstrate. Columns:
 *
 * <pre>
 * source_list,source_uid,primary_name,subject_type,aliases,countries,programs,remarks
 * </pre>
 *
 * with {@code aliases}, {@code countries} and {@code programs} pipe-delimited.
 */
@Component
public class SampleWatchlistCsvParser {

    private static final String MULTI_VALUE_DELIMITER = "\\|";

    public List<WatchlistEntry> parse(Reader reader) throws IOException {
        Instant loadedAt = Instant.now();
        List<WatchlistEntry> entries = new ArrayList<>();

        try (CSVReaderHeaderAware csv = new CSVReaderHeaderAware(reader)) {
            Map<String, String> row;
            while ((row = csv.readMap()) != null) {
                String primaryName = value(row, "primary_name");
                if (primaryName.isEmpty()) {
                    continue;
                }
                entries.add(WatchlistEntry.builder()
                        .id(UUID.randomUUID())
                        .sourceList(ListSource.valueOf(valueOrDefault(row, "source_list", "OFAC_SDN")))
                        .sourceUid(value(row, "source_uid"))
                        .primaryName(primaryName)
                        .subjectType(SubjectType.valueOf(valueOrDefault(row, "subject_type", "ENTITY")))
                        .aliases(split(value(row, "aliases")))
                        .countries(split(value(row, "countries")))
                        .programs(split(value(row, "programs")))
                        .remarks(emptyToNull(value(row, "remarks")))
                        .loadedAt(loadedAt)
                        .build());
            }
        } catch (CsvValidationException e) {
            throw new IOException("Malformed watchlist CSV", e);
        }
        return entries;
    }

    private List<String> split(String raw) {
        if (raw.isEmpty()) {
            return List.of();
        }
        return Arrays.stream(raw.split(MULTI_VALUE_DELIMITER))
                .map(String::trim)
                .filter(part -> !part.isEmpty())
                .toList();
    }

    private String value(Map<String, String> row, String column) {
        String raw = row.get(column);
        return raw == null ? "" : raw.trim();
    }

    private String valueOrDefault(Map<String, String> row, String column, String fallback) {
        String raw = value(row, column);
        return raw.isEmpty() ? fallback : raw;
    }

    private String emptyToNull(String value) {
        return value.isEmpty() ? null : value;
    }
}
