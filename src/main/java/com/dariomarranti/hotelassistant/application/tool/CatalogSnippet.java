package com.dariomarranti.hotelassistant.application.tool;

public record CatalogSnippet(
        String id,
        String hotelId,
        String category,
        String content,
        double score
) {
}
