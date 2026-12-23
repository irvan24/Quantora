package com.quantora.backend.portfolio.dto;

import java.util.List;

public record PortfolioResponse(PortfolioSummary summary, List<HoldingResponse> holdings) {
}
