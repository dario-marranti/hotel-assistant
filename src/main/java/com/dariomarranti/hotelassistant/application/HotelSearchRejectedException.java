package com.dariomarranti.hotelassistant.application;

/** hotel-search respondió 4xx: la petición es inválida y reintentarla no sirve. */
public class HotelSearchRejectedException extends RuntimeException {

    public HotelSearchRejectedException(String message) {
        super(message);
    }
}
