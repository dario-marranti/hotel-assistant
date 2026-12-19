package com.dariomarranti.hotelassistant.application.port.out;

import java.util.List;

public interface HotelCatalogSearchPort {

    List<RetrievedChunk> search(String query, String hotelId, int topK, double minScore);

    void upsertAll(List<CatalogDocument> documents);

    record CatalogDocument(String id, String hotelId, String category, String content) {}

    record RetrievedChunk(String id, String hotelId, String category, String content, double score) {}
}