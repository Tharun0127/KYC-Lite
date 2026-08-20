package com.kyclite.common.error;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Turns every failure into an RFC 7807 {@code application/problem+json} body.
 *
 * <p>Each response carries an {@code errorCode} property. Clients branch on that rather
 * than on the HTTP status, because the compliance rules deliberately reuse statuses:
 * a sanctions block, an edit of a submitted case and a stale-write clash are all 409,
 * and the UI has to tell them apart to show the right message.
 *
 * <p>Registered at lowest precedence so a service can add its own advice for the
 * exceptions only it knows about.
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class RestExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(RestExceptionHandler.class);

    private static final String TYPE_PREFIX = "https://kyc-lite.internal/problems/";
    private static final String PROPERTY_ERROR_CODE = "errorCode";
    private static final String PROPERTY_TIMESTAMP = "timestamp";
    private static final String PROPERTY_PATH = "path";
    private static final String PROPERTY_VIOLATIONS = "violations";

    @ExceptionHandler(KycException.class)
    public ProblemDetail handleKyc(KycException ex, HttpServletRequest request) {
        ErrorCode code = ex.getErrorCode();
        log.info("{} on {}: {}", code, request.getRequestURI(), ex.getMessage());

        ProblemDetail problem = base(code, code.status(), ex.getMessage(), request);
        ex.getProperties().forEach(problem::setProperty);
        return problem;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleBeanValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        List<Map<String, String>> violations = ex.getBindingResult().getFieldErrors().stream()
                .map(this::describe)
                .toList();

        ProblemDetail problem = base(ErrorCode.VALIDATION_FAILED, HttpStatus.BAD_REQUEST,
                "One or more fields failed validation", request);
        problem.setProperty(PROPERTY_VIOLATIONS, violations);
        return problem;
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleConstraintViolation(ConstraintViolationException ex, HttpServletRequest request) {
        List<Map<String, String>> violations = ex.getConstraintViolations().stream()
                .map(this::describe)
                .toList();

        ProblemDetail problem = base(ErrorCode.VALIDATION_FAILED, HttpStatus.BAD_REQUEST,
                "One or more parameters failed validation", request);
        problem.setProperty(PROPERTY_VIOLATIONS, violations);
        return problem;
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ProblemDetail handleMalformedRequest(Exception ex, HttpServletRequest request) {
        return base(ErrorCode.VALIDATION_FAILED, HttpStatus.BAD_REQUEST,
                "The request could not be read: " + rootMessage(ex), request);
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex, HttpServletRequest request) {
        // Unexpected failures are logged with the stack trace but never described to the
        // caller: an internal message can leak schema and topology detail.
        log.error("Unhandled failure on {}", request.getRequestURI(), ex);

        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        problem.setTitle("Internal Server Error");
        problem.setDetail("The request could not be completed");
        problem.setType(URI.create(TYPE_PREFIX + "internal-error"));
        problem.setProperty(PROPERTY_ERROR_CODE, "INTERNAL_ERROR");
        problem.setProperty(PROPERTY_TIMESTAMP, Instant.now().toString());
        problem.setProperty(PROPERTY_PATH, request.getRequestURI());
        return problem;
    }

    /** Shared shape so every problem body looks the same regardless of origin. */
    protected ProblemDetail base(ErrorCode code, HttpStatus status, String detail, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatus(status);
        problem.setTitle(status.getReasonPhrase());
        problem.setDetail(detail);
        problem.setType(URI.create(TYPE_PREFIX + code.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-')));
        problem.setProperty(PROPERTY_ERROR_CODE, code.name());
        problem.setProperty(PROPERTY_TIMESTAMP, Instant.now().toString());
        problem.setProperty(PROPERTY_PATH, request.getRequestURI());
        return problem;
    }

    private Map<String, String> describe(FieldError error) {
        Map<String, String> violation = new LinkedHashMap<>();
        violation.put("field", error.getField());
        violation.put("message", error.getDefaultMessage() == null ? "is invalid" : error.getDefaultMessage());
        return violation;
    }

    private Map<String, String> describe(ConstraintViolation<?> violation) {
        Map<String, String> described = new LinkedHashMap<>();
        described.put("field", violation.getPropertyPath().toString());
        described.put("message", violation.getMessage());
        return described;
    }

    private String rootMessage(Throwable ex) {
        Throwable cursor = ex;
        while (cursor.getCause() != null && cursor.getCause() != cursor) {
            cursor = cursor.getCause();
        }
        return cursor.getMessage() == null ? ex.getClass().getSimpleName() : cursor.getMessage();
    }
}
