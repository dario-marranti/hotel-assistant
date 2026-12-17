package com.dariomarranti.hotelassistant.domain;

import java.time.LocalDate;
import java.util.List;

public record SearchParams(
        String hotelId,
        LocalDate checkIn,
        LocalDate checkOut,
        List<Integer> ages
) {
    public SearchParams {
        if (hotelId == null || !hotelId.matches("[a-zA-Z0-9]+")) {
            throw new InvalidSearchParamsException(
                    "hotelId debe ser alfanumérico"
            );
        }

        if (checkIn == null || checkOut == null) {
            throw new InvalidSearchParamsException(
                    "Las fechas de entrada y salida son obligatorias"
            );
        }

        if (!checkIn.isBefore(checkOut)) {
            throw new InvalidSearchParamsException(
                    "checkIn debe ser anterior a checkOut"
            );
        }

        if (ages == null || ages.isEmpty() || ages.size() > 20) {
            throw new InvalidSearchParamsException(
                    "Debe haber entre 1 y 20 huéspedes"
            );
        }

        if (ages.stream().anyMatch(
                age -> age == null || age < 0 || age > 120
        )) {
            throw new InvalidSearchParamsException(
                    "Cada edad debe estar entre 0 y 120"
            );
        }

        ages = List.copyOf(ages);
    }
}