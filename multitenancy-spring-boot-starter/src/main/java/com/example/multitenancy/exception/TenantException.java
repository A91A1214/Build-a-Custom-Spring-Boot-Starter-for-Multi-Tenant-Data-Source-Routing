package com.example.multitenancy.exception;

public class TenantException extends RuntimeException {
    public TenantException(String message) {
        super(message);
    }
}
