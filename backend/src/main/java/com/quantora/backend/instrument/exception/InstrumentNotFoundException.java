package com.quantora.backend.instrument.exception;

import com.quantora.backend.common.exception.NotFoundException;

public class InstrumentNotFoundException extends NotFoundException {

    public InstrumentNotFoundException(String symbol) {
        super("We could not find a company for ticker " + symbol + ".");
    }
}
