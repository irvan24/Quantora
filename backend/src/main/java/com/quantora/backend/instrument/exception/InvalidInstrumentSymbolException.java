package com.quantora.backend.instrument.exception;

import com.quantora.backend.common.exception.BadRequestException;

public class InvalidInstrumentSymbolException extends BadRequestException {

    public InvalidInstrumentSymbolException() {
        super("Enter a ticker like AAPL or VWCE.");
    }
}
