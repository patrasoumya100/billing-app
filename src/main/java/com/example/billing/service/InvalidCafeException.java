package com.example.billing.service;

public class InvalidCafeException extends RuntimeException {
    public InvalidCafeException(String message) {
        super(message);
    }
}
