package com.dariomarranti.hotelassistant.application.tool;

import com.dariomarranti.hotelassistant.domain.SearchCountFound;
import com.dariomarranti.hotelassistant.domain.SearchCountLookupResult;
import com.dariomarranti.hotelassistant.domain.SearchCountPending;

/** Traduce el resultado de consultar un conteo al resultado de herramienta que ve el modelo. */
public final class CountLookupMapper {

    private CountLookupMapper() {
    }

    public static ToolExecutionResult toToolResult(SearchCountLookupResult lookup) {
        return switch (lookup) {
            case SearchCountFound found -> new SearchCountFoundResult(found.search());
            case SearchCountPending pending -> new SearchCountPendingResult(pending.searchId());
        };
    }
}
