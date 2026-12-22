package com.universaldatabasegateway.exception;

import org.springframework.http.HttpStatus;

public class ResourceNotFoundException extends GatewayException {
    public ResourceNotFoundException(String message) {
        super("NOT_FOUND", message, HttpStatus.NOT_FOUND);
    }
}
