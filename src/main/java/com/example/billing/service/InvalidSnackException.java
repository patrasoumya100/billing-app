package com.example.billing.service;

/** A snacks request that cannot be carried out; the message is shown to the user. */
public class InvalidSnackException extends RuntimeException {
    public InvalidSnackException(String message) {
        super(message);
    }
}
