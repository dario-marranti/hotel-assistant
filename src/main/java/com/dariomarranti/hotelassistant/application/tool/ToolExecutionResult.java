package com.dariomarranti.hotelassistant.application.tool;

public sealed interface ToolExecutionResult
        permits RegisterSearchResult,
        SearchCountFoundResult,
        SearchCountPendingResult,
        CatalogSearchResult,
        ToolExecutionFailure {
}