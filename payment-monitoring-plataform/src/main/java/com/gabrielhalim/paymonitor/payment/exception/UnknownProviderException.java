package com.gabrielhalim.paymonitor.payment.exception;

public class UnknownProviderException extends RuntimeException {

    public UnknownProviderException(String provider) {
        super("Unknown payment provider: " + provider);
    }
}