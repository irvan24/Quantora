package com.quantora.backend.portfolio.exception;

import com.quantora.backend.common.exception.BadRequestException;

public class HoldingTooLargeException extends BadRequestException {

    public HoldingTooLargeException() {
        super("Number of shares has too many digits");
    }
}
