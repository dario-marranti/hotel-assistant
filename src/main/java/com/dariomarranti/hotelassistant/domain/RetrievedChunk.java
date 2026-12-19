package com.dariomarranti.hotelassistant.domain;

public record RetrievedChunk(
        String documentId,
        String hotelId,
        String category,
        String content,
        double score
) {}