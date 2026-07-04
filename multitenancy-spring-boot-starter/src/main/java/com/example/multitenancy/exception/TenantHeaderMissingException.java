package com.example.multitenancy.exception;

public class TenantHeaderMissingException extends TenantException {
    public TenantHeaderMissingException(String message) {
        super(message);
    }
}
