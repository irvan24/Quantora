package com.quantora.backend.auth.exception;

import com.quantora.backend.common.exception.ConflictException;

public class EmailAlreadyExistsException extends ConflictException {

    public EmailAlreadyExistsException() {
        super("Email already in use");
    }
}
