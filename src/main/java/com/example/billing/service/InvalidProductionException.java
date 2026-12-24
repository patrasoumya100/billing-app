package com.example.billing.service;

/** A production entry that cannot be saved; the message is shown to the user. */
public class InvalidProductionException extends RuntimeException {
    public InvalidProductionException(String message) {
        super(message);
    }
}
