package com.gabrielhalim.paymonitor.payment.exception;

/** The same Idempotency-Key was reused with a different request body. */
public class IdempotencyKeyConflictException extends RuntimeException {

    public IdempotencyKeyConflictException(String key) {
        super("Idempotency key '%s' was already used with a different request".formatted(key));
    }
}