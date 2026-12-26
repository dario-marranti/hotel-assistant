package com.dariomarranti.hotelassistant.eval;

import com.dariomarranti.hotelassistant.application.port.out.HotelCatalogSearchPort;
import com.dariomarranti.hotelassistant.domain.CatalogDocument;
import com.dariomarranti.hotelassistant.domain.RetrievedChunk;
import java.util.ArrayList;
import java.util.List;

/** Catálogo RAG falso: devuelve fragmentos fijos (o falla), y registra con qué parámetros se lo consultó. */
final class ScenarioCatalog implements HotelCatalogSearchPort {

    record Call(String query, String hotelId, int topK, double minScore) {
    }

    private final Scenario.CatalogConfig config;
    private final List<Call> calls = new ArrayList<>();

    ScenarioCatalog(Scenario.CatalogConfig config) {
        this.config = config;
    }

    @Override
    public List<RetrievedChunk> search(String query, String hotelId, int topK, double minScore) {
        calls.add(new Call(query, hotelId, topK, minScore));
        if (config.down()) {
            throw new IllegalStateException("jdbc:postgresql://db-interna:5432 connection refused (simulado)");
        }
        return config.chunks();
    }

    @Override
    public void upsertAll(List<CatalogDocument> documents) {
        throw new UnsupportedOperationException("La evaluación no escribe en el catálogo");
    }

    List<Call> calls() {
        return calls;
    }
}
