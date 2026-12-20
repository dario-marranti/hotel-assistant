package com.dariomarranti.hotelassistant.application.port.out;

import com.dariomarranti.hotelassistant.domain.CatalogDocument;
import com.dariomarranti.hotelassistant.domain.RetrievedChunk;
import java.util.List;

public interface HotelCatalogSearchPort {

    List<RetrievedChunk> search(String query, String hotelId, int topK, double minScore);

    void upsertAll(List<CatalogDocument> documents);
}