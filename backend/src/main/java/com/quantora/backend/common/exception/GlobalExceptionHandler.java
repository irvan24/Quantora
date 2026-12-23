package com.quantora.backend.common.exception;

import com.quantora.backend.auth.exception.InvalidRefreshTokenException;
import com.quantora.backend.security.request.RequestBodyTooLargeException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import tools.jackson.databind.exc.InvalidFormatException;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Every error leaves as {@code {"message": ...}} (plus {@code errors} for validation), never
 * with a stack trace. Domain errors extend {@link ApiException} and need no handler of their own.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(InvalidRefreshTokenException.class)
    public ResponseEntity<Map<String, String>> handleInvalidRefreshToken(InvalidRefreshTokenException ex) {
        log.warn("auth.refresh.failure");
        return handleApiException(ex);
    }

    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<Map<String, String>> handleTooManyRequests(TooManyRequestsException ex) {
        var response = ResponseEntity.status(ex.status()).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("message", ex.getMessage()));
        if (ex.retryAfterSeconds() != null) {
            return ResponseEntity.status(ex.status()).contentType(MediaType.APPLICATION_JSON)
                    .header("Retry-After", String.valueOf(ex.retryAfterSeconds()))
                    .body(Map.of("message", ex.getMessage()));
        }
        return response;
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Map<String, String>> handleApiException(ApiException ex) {
        return message(ex.status(), ex.getMessage());
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<Map<String, String>> handleAuthentication() {
        return message(HttpStatus.UNAUTHORIZED, "Unauthorized");
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String, String>> handleAccessDenied() {
        return message(HttpStatus.FORBIDDEN, "Forbidden");
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<Map<String, String>> handleConcurrentUpdate() {
        return message(HttpStatus.CONFLICT, "This record was changed at the same time. Reload and try again.");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> handleDataIntegrity(DataIntegrityViolationException ex) {
        String cause = String.valueOf(ex.getMostSpecificCause().getMessage()).toLowerCase(Locale.ROOT);
        if (cause.contains("email") || cause.contains("users_email")) {
            return message(HttpStatus.CONFLICT, "Email already in use");
        }
        log.error("Data integrity violation", ex);
        return message(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleUnreadableBody(HttpMessageNotReadableException ex) {
        Throwable rootCause = ex.getMostSpecificCause();
        if (rootCause instanceof RequestBodyTooLargeException) {
            return json(HttpStatus.PAYLOAD_TOO_LARGE, Map.of("message", "Request body too large"));
        }
        if (rootCause instanceof InvalidFormatException invalidFormat
                && invalidFormat.getTargetType() != null
                && invalidFormat.getTargetType().isEnum()) {
            String field = "value";
            if (!invalidFormat.getPath().isEmpty()) {
                String pathField = invalidFormat.getPath().getLast().getPropertyName();
                if (pathField != null) {
                    field = pathField;
                }
            }
            return json(HttpStatus.BAD_REQUEST, validationBody(Map.of(field, "Invalid value")));
        }
        return json(HttpStatus.BAD_REQUEST, Map.of("message", "Invalid request body"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidationErrors(MethodArgumentNotValidException ex) {
        Map<String, String> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
                .collect(Collectors.toMap(
                        FieldError::getField,
                        FieldError::getDefaultMessage,
                        (first, second) -> first,
                        LinkedHashMap::new
                ));
        ex.getBindingResult().getGlobalErrors().forEach(error ->
                fieldErrors.putIfAbsent(error.getObjectName(), error.getDefaultMessage())
        );
        return json(HttpStatus.BAD_REQUEST, validationBody(fieldErrors));
    }

    /**
     * Last line of defence: framework errors (404, 405, 415, ...) keep their status with a
     * generic message, anything else becomes an opaque 500. Internals are only logged.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, String>> handleUnexpected(Exception ex, HttpServletRequest request) {
        if (ex instanceof ErrorResponse errorResponse) {
            HttpStatus status = HttpStatus.resolve(errorResponse.getStatusCode().value());
            String text = status == null ? "Request failed" : status.getReasonPhrase();
            return json(errorResponse.getStatusCode(), Map.of("message", text));
        }
        log.error("Unhandled exception on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return message(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error");
    }

    private static ResponseEntity<Map<String, String>> message(HttpStatus status, String text) {
        return json(status, Map.of("message", text));
    }

    private static <T> ResponseEntity<T> json(HttpStatusCode status, T body) {
        // Streaming endpoints still use the standard JSON contract before committing a stream.
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(body);
    }

    private static Map<String, Object> validationBody(Map<String, String> errors) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", "Validation failed");
        body.put("errors", errors);
        return body;
    }
}
