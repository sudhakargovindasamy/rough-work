package com.universaldatabasegateway.exception;

import org.springframework.http.HttpStatus;

public class DatabaseConnectionException extends GatewayException {
    public DatabaseConnectionException(String errorCode, String safeMessage, HttpStatus status) {
        super(errorCode, safeMessage, status);
    }

    public DatabaseConnectionException(String errorCode, String safeMessage) {
        super(errorCode, safeMessage, HttpStatus.BAD_GATEWAY);
    }
}
