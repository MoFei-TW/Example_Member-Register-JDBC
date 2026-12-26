package com.example.demo.common.exception;

public class InvalidCsrfTokenException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public InvalidCsrfTokenException(String message) {
        super(message);
    }
}
