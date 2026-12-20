package com.dariomarranti.hotelassistant.application.tool;

import com.dariomarranti.hotelassistant.domain.RetrievedChunk;
import java.util.List;

public record CatalogSearchResult(
        String query,
        String hotelId,
        List<RetrievedChunk> results
) implements ToolExecutionResult {

    public CatalogSearchResult {
        results = results == null ? List.of() : List.copyOf(results);
    }
}