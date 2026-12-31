package com.nandhatech.nexusobe.exception;

import java.util.Collections;
import java.util.Map;

public class ApiDomainException extends RuntimeException {
    private final int status;
    private final String code;
    private final Map<String, Object> details;

    public ApiDomainException(int status, String code, String message) {
        this(status, code, message, Collections.emptyMap());
    }

    public ApiDomainException(int status, String code, String message, Map<String, Object> details) {
        super(message);
        this.status = status;
        this.code = code;
        this.details = details != null ? details : Collections.emptyMap();
    }

    public int getStatus() { return status; }
    public String getCode() { return code; }
    public Map<String, Object> getDetails() { return details; }
}
