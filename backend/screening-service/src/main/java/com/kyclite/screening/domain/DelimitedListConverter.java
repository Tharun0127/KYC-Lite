package com.kyclite.screening.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.Arrays;
import java.util.List;

/**
 * Persists a short list of codes as one semicolon-delimited column.
 *
 * <p>Sanctions programmes and country tags are displayed with the entry and never
 * joined, filtered or aggregated on, so a child table would buy nothing but an extra
 * round trip per row across a list that is scanned in bulk at startup.
 */
@Converter
public class DelimitedListConverter implements AttributeConverter<List<String>, String> {

    private static final String DELIMITER = ";";

    @Override
    public String convertToDatabaseColumn(List<String> attribute) {
        if (attribute == null || attribute.isEmpty()) {
            return null;
        }
        return String.join(DELIMITER, attribute);
    }

    @Override
    public List<String> convertToEntityAttribute(String dbData) {
        if (dbData == null || dbData.isBlank()) {
            return List.of();
        }
        return Arrays.stream(dbData.split(DELIMITER))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .toList();
    }
}
