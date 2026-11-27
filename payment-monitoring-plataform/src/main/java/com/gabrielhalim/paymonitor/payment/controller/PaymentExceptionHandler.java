package com.gabrielhalim.paymonitor.payment.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.gabrielhalim.paymonitor.common.exception.Problems;
import com.gabrielhalim.paymonitor.payment.exception.IdempotencyKeyConflictException;
import com.gabrielhalim.paymonitor.payment.exception.InvalidStatusTransitionException;
import com.gabrielhalim.paymonitor.payment.exception.PaymentNotFoundException;
import com.gabrielhalim.paymonitor.payment.exception.UnknownProviderException;

/** Maps payment-domain exceptions to HTTP responses. Consulted before the global handler. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PaymentExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(PaymentExceptionHandler.class);

    @ExceptionHandler(PaymentNotFoundException.class)
    public ProblemDetail handleNotFound(PaymentNotFoundException ex) {
        return Problems.of(HttpStatus.NOT_FOUND, "Payment not found", ex.getMessage());
    }

    @ExceptionHandler(InvalidStatusTransitionException.class)
    public ProblemDetail handleInvalidTransition(InvalidStatusTransitionException ex) {
        log.warn("Rejected status transition: {}", ex.getMessage());
        return Problems.of(HttpStatus.CONFLICT, "Invalid status transition", ex.getMessage());
    }

    @ExceptionHandler(IdempotencyKeyConflictException.class)
    public ProblemDetail handleIdempotencyConflict(IdempotencyKeyConflictException ex) {
        log.warn("Idempotency key reuse with different content: {}", ex.getMessage());
        return Problems.of(HttpStatus.CONFLICT, "Idempotency key conflict", ex.getMessage());
    }

    @ExceptionHandler(UnknownProviderException.class)
    public ProblemDetail handleUnknownProvider(UnknownProviderException ex) {
        return Problems.of(HttpStatus.BAD_REQUEST, "Unknown provider", ex.getMessage());
    }
}