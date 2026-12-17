package com.dariomarranti.hotelassistant.application.port.out;

import com.dariomarranti.hotelassistant.application.HotelSearchRejectedException;
import com.dariomarranti.hotelassistant.application.HotelSearchUnavailableException;
import com.dariomarranti.hotelassistant.domain.SearchCountLookupResult;
import com.dariomarranti.hotelassistant.domain.SearchParams;

/**
 * Puerto de salida hacia el servicio hotel-search.
 */
public interface HotelSearchGateway {

    /**
     * Registra una búsqueda y devuelve su searchId.
     * No es idempotente: cada llamada crea una búsqueda.
     */
    String registerSearch(SearchParams params)
            throws HotelSearchRejectedException, HotelSearchUnavailableException;

    /**
     * Consulta el conteo de búsquedas idénticas.
     *
     * Devuelve Found si el resultado está disponible o Pending
     * si todavía no se encuentra persistido.
     */
    SearchCountLookupResult getCount(String searchId)
            throws HotelSearchRejectedException, HotelSearchUnavailableException;
}