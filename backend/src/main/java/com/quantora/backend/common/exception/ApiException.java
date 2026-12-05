package com.quantora.backend.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Base for errors whose message is safe to show to the client. {@link GlobalExceptionHandler}
 * turns any subclass into {@code {"message": ...}} with {@link #status()}.
 */
public abstract class ApiException extends RuntimeException {

    private final HttpStatus status;

    protected ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    protected ApiException(HttpStatus status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
