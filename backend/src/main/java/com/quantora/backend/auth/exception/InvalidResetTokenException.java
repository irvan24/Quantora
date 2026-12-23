package com.quantora.backend.auth.exception;

import com.quantora.backend.common.exception.BadRequestException;

public class InvalidResetTokenException extends BadRequestException {

    public InvalidResetTokenException() {
        super("Invalid or expired reset token");
    }
}
