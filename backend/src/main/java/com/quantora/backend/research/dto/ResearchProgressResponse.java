package com.quantora.backend.research.dto;

import com.quantora.backend.research.enums.ResearchArea;

import java.util.List;

public record ResearchProgressResponse(String symbol, List<ResearchArea> reviewedAreas) {
}
