package com.quantora.backend.common.exception;

import org.springframework.http.HttpStatus;

public class TooManyRequestsException extends ApiException {

    private final Long retryAfterSeconds;

    public TooManyRequestsException() {
        this("Too many requests. Please try again later.");
    }

    public TooManyRequestsException(String message) {
        this(message, (Long) null);
    }

    public TooManyRequestsException(String message, long retryAfterSeconds) {
        this(message, Long.valueOf(Math.max(1, retryAfterSeconds)));
    }

    public TooManyRequestsException(String message, Throwable cause) {
        super(HttpStatus.TOO_MANY_REQUESTS, message, cause);
        this.retryAfterSeconds = null;
    }

    private TooManyRequestsException(String message, Long retryAfterSeconds) {
        super(HttpStatus.TOO_MANY_REQUESTS, message);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public Long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
