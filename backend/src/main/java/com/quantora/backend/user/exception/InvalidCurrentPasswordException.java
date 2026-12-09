package com.quantora.backend.user.exception;

import com.quantora.backend.common.exception.ForbiddenException;

public class InvalidCurrentPasswordException extends ForbiddenException {

    public InvalidCurrentPasswordException() {
        super("Current password is incorrect");
    }
}
