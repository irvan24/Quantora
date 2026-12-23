package com.quantora.backend.auth.exception;

import com.quantora.backend.common.exception.BadRequestException;

public class InvalidVerificationTokenException extends BadRequestException {

    public InvalidVerificationTokenException() {
        super("Invalid or expired verification token");
    }

    public InvalidVerificationTokenException(String message) {
        super(message);
    }
}
