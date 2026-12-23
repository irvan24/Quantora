package com.quantora.backend.reflect.dto;

import com.quantora.backend.reflect.enums.ThesisStatus;

public record ThesisStatusView(Long id, String symbol, ThesisStatus status) {
}
