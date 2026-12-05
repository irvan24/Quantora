package com.quantora.backend.auth.exception;

import com.quantora.backend.common.exception.UnauthorizedException;

public class InvalidRefreshTokenException extends UnauthorizedException {

    public InvalidRefreshTokenException() {
        super("Invalid or expired refresh token");
    }
}
