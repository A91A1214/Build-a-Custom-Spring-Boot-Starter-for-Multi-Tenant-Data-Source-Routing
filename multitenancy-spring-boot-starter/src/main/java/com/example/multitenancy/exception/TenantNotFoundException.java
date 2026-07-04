package com.example.multitenancy.exception;

public class TenantNotFoundException extends TenantException {
    public TenantNotFoundException(String message) {
        super(message);
    }
}
