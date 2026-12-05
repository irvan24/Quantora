package com.quantora.backend.research;

import com.quantora.backend.research.entity.ResearchAreasConverter;
import com.quantora.backend.research.enums.ResearchArea;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ResearchAreasConverterTest {

    private final ResearchAreasConverter converter = new ResearchAreasConverter();

    @Test
    void storesAreasInEnumOrder() {
        assertThat(converter.convertToDatabaseColumn(Set.of(ResearchArea.RISKS, ResearchArea.BUSINESS))).isEqualTo("BUSINESS,RISKS");
        assertThat(converter.convertToDatabaseColumn(Set.of())).isEmpty();
    }

    @Test
    void readsBackAndDropsUnknownNames() {
        assertThat(converter.convertToEntityAttribute("GROWTH,LEGACY,RISKS"))
                .isEqualTo(EnumSet.of(ResearchArea.GROWTH, ResearchArea.RISKS));
        assertThat(converter.convertToEntityAttribute("")).isEmpty();
    }
}
