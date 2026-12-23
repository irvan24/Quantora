package com.quantora.backend.research.entity;

import com.quantora.backend.research.enums.ResearchArea;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

/** Stores a set of areas as comma-separated names in enum order; unknown names are dropped. */
@Converter
public class ResearchAreasConverter implements AttributeConverter<Set<ResearchArea>, String> {

    @Override
    public String convertToDatabaseColumn(Set<ResearchArea> areas) {
        if (areas == null || areas.isEmpty()) {
            return "";
        }
        return EnumSet.copyOf(areas).stream().map(Enum::name).collect(Collectors.joining(","));
    }

    @Override
    public Set<ResearchArea> convertToEntityAttribute(String column) {
        Set<ResearchArea> areas = EnumSet.noneOf(ResearchArea.class);
        if (column == null || column.isBlank()) {
            return areas;
        }
        Arrays.stream(column.split(","))
                .map(String::trim)
                .forEach(name -> Arrays.stream(ResearchArea.values())
                        .filter(area -> area.name().equals(name))
                        .findFirst()
                        .ifPresent(areas::add));
        return areas;
    }
}
