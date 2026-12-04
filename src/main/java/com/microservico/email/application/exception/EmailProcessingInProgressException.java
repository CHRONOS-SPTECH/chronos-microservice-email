package com.microservico.email.application.exception;

public class EmailProcessingInProgressException extends RuntimeException {
    public EmailProcessingInProgressException() {
        super("An email with this messageId is already being processed");
    }
}
