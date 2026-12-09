package com.quantora.backend.portfolio.dto;

import com.quantora.backend.reflect.enums.ThesisStatus;

public record HoldingThesis(Long id, ThesisStatus status) {
}
