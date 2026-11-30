package com.cumulocity.sdk.client.notification2.exception;

import lombok.Getter;

public class Notifications2FieldInvalidException extends RuntimeException{
    @Getter private final String field;
    public Notifications2FieldInvalidException(String field, String value) {
        this(field, value, "letters and digits");
    }

    public Notifications2FieldInvalidException(String field, String value, String allowedCharacters) {
        super(field + " '" + value + "' is invalid. It can only contain " + allowedCharacters);
        this.field = field;
    }
}
