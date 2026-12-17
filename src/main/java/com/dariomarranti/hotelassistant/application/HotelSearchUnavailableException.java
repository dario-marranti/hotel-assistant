package com.dariomarranti.hotelassistant.application;

/** hotel-search no respondió (timeout, red caída o 5xx). */
public class HotelSearchUnavailableException extends RuntimeException {

    public HotelSearchUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
