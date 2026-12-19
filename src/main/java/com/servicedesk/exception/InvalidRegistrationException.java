package com.servicedesk.exception;

public class InvalidRegistrationException extends RuntimeException {

    public static final String MESSAGE =
            "Invalid employee registration details or registration code.";

    public InvalidRegistrationException() {
        super(MESSAGE);
    }

    public InvalidRegistrationException(String message) {
        super(message);
    }
}