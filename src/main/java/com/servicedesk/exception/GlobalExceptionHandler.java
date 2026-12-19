package com.servicedesk.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.*;
import org.springframework.dao.*;
import org.springframework.http.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.converter.HttpMessageNotReadableException;

@RestControllerAdvice
public class GlobalExceptionHandler {
    public record Failure(Instant timestamp, int status, String error, String message,
                          String path, String code, String correlationId, Map<String,String> fieldErrors) {}

    public static Failure failure(int code, String path, Map<String,String> fields) {
        String message = switch (code) {
            case 400 -> "Invalid request";
            case 401 -> "Authentication required or invalid";
            case 403 -> "Access denied";
            case 404 -> "Resource not found";
            case 409 -> "Data or workflow conflict";
            case 413 -> "Provide a body up to 64 KiB with Content-Length";
            case 429 -> "Too many requests";
            default -> "Request failed";
        };
        return new Failure(Instant.now(), code, HttpStatus.valueOf(code).getReasonPhrase(), message, path, HttpStatus.valueOf(code).name(), com.servicedesk.security.RequestContext.id(), fields);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Failure> handle(Exception ex, HttpServletRequest request) {
        Map<String,String> fields = new TreeMap<>();
        // Do not distinguish an unknown invitation from a consumed code or a duplicate account.
        if (ex instanceof InvalidRegistrationException ||
                (request.getRequestURI().endsWith("/api/auth/register") &&
                        (ex instanceof DataIntegrityViolationException || ex instanceof ConcurrencyFailureException))) {
            var failure = failure(400, request.getRequestURI(), fields);
            return ResponseEntity.badRequest().body(new Failure(failure.timestamp(), 400, failure.error(),
                    InvalidRegistrationException.MESSAGE, failure.path(), failure.code(),
                    failure.correlationId(), fields));
        }
        int code = switch (ex) {
            case MethodArgumentNotValidException invalid -> {
                invalid.getFieldErrors().forEach(e -> fields.putIfAbsent(e.getField(), e.getDefaultMessage()));
                yield 400;
            }
            case AuthenticationException ignored -> 401;
            case AccessDeniedException ignored -> 403;
            case NoSuchElementException ignored -> 404;
            case DuplicateEmailException ignored -> 409;
            case IllegalStateException ignored -> 409;
            case DataIntegrityViolationException ignored -> 409;
            case ConcurrencyFailureException ignored -> 409;
            case IllegalArgumentException ignored -> 400;
            case TypeMismatchException ignored -> 400;
            case HttpMessageNotReadableException ignored -> 400;
            case ErrorResponse error -> error.getStatusCode().value();
            default -> 500;
        };
        return ResponseEntity.status(code).body(failure(code, request.getRequestURI(), fields));
    }
}
