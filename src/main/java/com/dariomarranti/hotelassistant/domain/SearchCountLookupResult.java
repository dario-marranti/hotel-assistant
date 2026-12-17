package com.dariomarranti.hotelassistant.domain;

public sealed interface SearchCountLookupResult
        permits SearchCountFound, SearchCountPending {
}