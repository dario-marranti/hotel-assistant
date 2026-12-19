package com.dariomarranti.hotelassistant.application.tool;

public record SearchHotelCatalogRequest(
        String query,
        String hotelId,
        Integer topK,
        Double minScore
) {}
