package com.quantora.backend.portfolio.exception;

import com.quantora.backend.common.exception.ConflictException;

public class HoldingLimitReachedException extends ConflictException {

    public HoldingLimitReachedException(int limit) {
        super("A portfolio can track up to " + limit + " holdings");
    }
}
