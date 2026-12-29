package com.nandhatech.nexusobe.dto.exam;

public class ConfigValidationError {
    public String field;
    public String code;
    public String message;

    public ConfigValidationError() {}

    public ConfigValidationError(String field, String code, String message) {
        this.field = field;
        this.code = code;
        this.message = message;
    }
}
