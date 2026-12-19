package com.dariomarranti.hotelassistant.application.tool;

import java.util.List;

public record SearchHotelCatalogResponse(
        List<CatalogSnippet> results
) {
}
