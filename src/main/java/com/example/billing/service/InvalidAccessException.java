package com.example.billing.service;

/** A role or user change that is not allowed; the message is shown to the owner. */
public class InvalidAccessException extends RuntimeException {
    public InvalidAccessException(String message) {
        super(message);
    }
}
