package com.quantora.backend.research.dto;

import com.quantora.backend.research.enums.ResearchArea;
import jakarta.validation.constraints.NotNull;

import java.util.Set;

public record ResearchProgressRequest(
        @NotNull(message = "Reviewed areas are required")
        Set<ResearchArea> reviewedAreas
) {
}
