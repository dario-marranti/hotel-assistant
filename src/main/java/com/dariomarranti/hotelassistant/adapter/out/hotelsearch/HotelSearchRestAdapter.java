package com.dariomarranti.hotelassistant.adapter.out.hotelsearch;

import com.dariomarranti.hotelassistant.application.HotelSearchRejectedException;
import com.dariomarranti.hotelassistant.application.HotelSearchUnavailableException;
import com.dariomarranti.hotelassistant.application.port.out.HotelSearchGateway;
import com.dariomarranti.hotelassistant.domain.*;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Adaptador REST hacia hotel-search.
 *
 * <p>Política de reintentos:
 * <ul>
 *   <li>{@code POST /search} NO se reintenta: no es idempotente, cada llamada crea una búsqueda
 *       y duplicarla distorsionaría el conteo.</li>
 *   <li>{@code GET /count} se reintenta ante errores de red o 5xx y también ante 404, porque el
 *       conteo se guarda de forma asíncrona vía Kafka y puede tardar un instante en aparecer.</li>
 * </ul>
 */
public class HotelSearchRestAdapter implements HotelSearchGateway {

    private static final DateTimeFormatter REQUEST_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final RestClient restClient;
    private final int maxAttempts;
    private final Duration retryBackoff;

    public HotelSearchRestAdapter(RestClient restClient, int maxAttempts, Duration retryBackoff) {
        this.restClient = restClient;
        this.maxAttempts = Math.max(1, maxAttempts);
        this.retryBackoff = retryBackoff;
    }

    @Override
    public String registerSearch(SearchParams params) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("hotelId", params.hotelId());
        body.put("checkIn", params.checkIn().format(REQUEST_DATE));
        body.put("checkOut", params.checkOut().format(REQUEST_DATE));
        body.put("ages", params.ages());

        try {
            SearchIdResponse response = restClient.post()
                    .uri("/search")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(SearchIdResponse.class);
            if (response == null || response.searchId() == null || response.searchId().isBlank()) {
                throw new HotelSearchUnavailableException("hotel-search devolvió una respuesta sin searchId", null);
            }
            return response.searchId();
        } catch (HttpClientErrorException e) {
            throw new HotelSearchRejectedException(
                    "hotel-search rechazó la búsqueda (HTTP " + e.getStatusCode().value() + ")");
        } catch (RestClientException e) {
            throw new HotelSearchUnavailableException("No se pudo contactar a hotel-search", e);
        }
    }

    @Override
    public SearchCountLookupResult getCount(String searchId) {
        RestClientException lastError = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                CountResponse response = restClient.get()
                        .uri(uri -> uri.path("/count")
                                .queryParam("searchId", searchId)
                                .build())
                        .retrieve()
                        .body(CountResponse.class);

                if (response == null || response.search() == null) {
                    throw new HotelSearchUnavailableException(
                            "hotel-search devolvió una respuesta incompleta",
                            null
                    );
                }

                return new SearchCountFound(toResult(response));

            } catch (HttpClientErrorException.NotFound e) {
                lastError = null;

            } catch (HttpClientErrorException e) {
                throw new HotelSearchRejectedException(
                        "hotel-search rechazó la consulta (HTTP "
                                + e.getStatusCode().value() + ")"
                );

            } catch (RestClientException e) {
                lastError = e;
            }

            if (attempt < maxAttempts) {
                pause();
            }
        }

        if (lastError != null) {
            throw new HotelSearchUnavailableException(
                    "No se pudo contactar a hotel-search",
                    lastError
            );
        }

        return new SearchCountPending(searchId);
    }

    private void pause() {
        if (retryBackoff == null || retryBackoff.isZero()) {
            return;
        }
        try {
            Thread.sleep(retryBackoff.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new HotelSearchUnavailableException("Consulta interrumpida", e);
        }
    }

    private static SearchCountResult toResult(CountResponse r) {
        SearchDto s = r.search();
        return new SearchCountResult(r.searchId(), s.hotelId(), s.checkIn(), s.checkOut(),
                s.ages() == null ? List.of() : s.ages(), r.count());
    }

    record SearchIdResponse(String searchId) { }

    record CountResponse(String searchId, SearchDto search, long count) { }

    record SearchDto(String hotelId, String checkIn, String checkOut, List<Integer> ages) { }
}
