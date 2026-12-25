package com.dariomarranti.hotelassistant.adapter.out.vectorstore;

import com.dariomarranti.hotelassistant.application.port.out.HotelCatalogSearchPort;
import com.dariomarranti.hotelassistant.domain.CatalogDocument;
import com.dariomarranti.hotelassistant.domain.RetrievedChunk;

import java.util.List;

/** Catálogo vacío: se usa cuando {@code assistant.rag.pgvector.enabled=false} (por ejemplo, en tests). */
public class EmptyCatalogSearchAdapter implements HotelCatalogSearchPort {

    @Override
    public List<RetrievedChunk> search(String query, String hotelId, int topK, double minScore) {
        return List.of();
    }

    @Override
    public void upsertAll(List<CatalogDocument> documents) {
        // nada que guardar
    }
}
