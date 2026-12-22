package com.universaldatabasegateway.exception;

import org.springframework.http.HttpStatus;

public class SecurityPolicyException extends GatewayException {
    public SecurityPolicyException(String errorCode, String message) {
        super(errorCode, message, HttpStatus.FORBIDDEN);
    }
}
