package com.example.billing.service;

public class InvalidCashException extends RuntimeException {

    public InvalidCashException(String message) {
        super(message);
    }
}
