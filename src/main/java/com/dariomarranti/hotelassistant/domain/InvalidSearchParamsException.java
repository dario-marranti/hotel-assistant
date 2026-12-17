package com.dariomarranti.hotelassistant.domain;

public class InvalidSearchParamsException extends RuntimeException {
    public InvalidSearchParamsException(String message) {
        super(message);
    }
}
