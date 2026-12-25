package com.dariomarranti.hotelassistant.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Parámetros de una búsqueda de hotel. Es la fuente única de las reglas de validación:
 * quien construya una instancia (por ejemplo, {@code ToolExecutor}) no las repite.
 */
public record SearchParams(
        String hotelId,
        LocalDate checkIn,
        LocalDate checkOut,
        List<Integer> ages
) {

    public static final int MAX_GUESTS = 20;
    public static final int MAX_AGE = 120;

    private static final Pattern HOTEL_ID = Pattern.compile("^[a-zA-Z0-9]+$");

    /** Un hotelId válido es alfanumérico. Lo reutilizan quienes aceptan un hotelId sin armar un SearchParams. */
    public static boolean isValidHotelId(String hotelId) {
        return hotelId != null && HOTEL_ID.matcher(hotelId).matches();
    }

    public SearchParams {
        if (!isValidHotelId(hotelId)) {
            throw new InvalidSearchParamsException("hotelId debe ser alfanumérico");
        }

        if (checkIn == null || checkOut == null) {
            throw new InvalidSearchParamsException("Las fechas de entrada y salida son obligatorias");
        }

        if (!checkIn.isBefore(checkOut)) {
            throw new InvalidSearchParamsException("checkIn debe ser anterior a checkOut");
        }

        if (ages == null || ages.isEmpty() || ages.size() > MAX_GUESTS) {
            throw new InvalidSearchParamsException("Debe haber entre 1 y " + MAX_GUESTS + " huéspedes");
        }

        if (ages.stream().anyMatch(age -> age == null || age < 0 || age > MAX_AGE)) {
            throw new InvalidSearchParamsException("Cada edad debe estar entre 0 y " + MAX_AGE);
        }

        ages = List.copyOf(ages);
    }
}
