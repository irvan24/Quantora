package com.quantora.backend.instrument.exception;

import com.quantora.backend.common.exception.BadRequestException;

public class InvalidStatementPeriodException extends BadRequestException {

    public InvalidStatementPeriodException() {
        super("Choose annual or quarterly filings.");
    }
}
