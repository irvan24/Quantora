package com.quantora.backend.marketdata;

import com.quantora.backend.common.exception.ServiceUnavailableException;

public class MarketDataUnavailableException extends ServiceUnavailableException {

    private static final String MESSAGE = "Company data is temporarily unavailable. Try again shortly.";

    public MarketDataUnavailableException() {
        super(MESSAGE);
    }

    public MarketDataUnavailableException(Throwable cause) {
        super(MESSAGE, cause);
    }
}
