package com.gabrielhalim.paymonitor.common.exception;

/** The request is syntactically valid but its parameters make no sense (bad sort field, inverted dates...). */
public class InvalidRequestException extends RuntimeException {

    public InvalidRequestException(String message) {
        super(message);
    }
}