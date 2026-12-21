package com.dariomarranti.hotelassistant.adapter.out.vectorstore;

import com.dariomarranti.hotelassistant.application.port.out.HotelCatalogSearchPort;
import com.dariomarranti.hotelassistant.domain.CatalogDocument;
import com.dariomarranti.hotelassistant.domain.RetrievedChunk;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;

public class PgVectorCatalogAdapter implements HotelCatalogSearchPort {

    private static final String META_HOTEL_ID = "hotelId";
    private static final String META_CATEGORY = "category";
    private static final String META_DOC_ID = "docId";

    private final VectorStore vectorStore;
    private final int defaultTopK;
    private final double defaultMinScore;

    public PgVectorCatalogAdapter(VectorStore vectorStore, int defaultTopK, double defaultMinScore) {
        this.vectorStore = Objects.requireNonNull(vectorStore, "vectorStore must not be null");
        this.defaultTopK = defaultTopK > 0 ? defaultTopK : 4;
        this.defaultMinScore = defaultMinScore;
    }

    @Override
    public List<RetrievedChunk> search(String query, String hotelId, int topK, double minScore) {
        if (query == null || query.isBlank()) {
            return List.of();
        }

        int effectiveTopK = topK > 0 ? topK : defaultTopK;
        double effectiveMinScore = minScore > 0 ? minScore : defaultMinScore;

        SearchRequest.Builder requestBuilder = SearchRequest.builder()
                .query(query.trim())
                .topK(effectiveTopK)
                .similarityThreshold(effectiveMinScore);

        if (hotelId != null && !hotelId.isBlank()) {
            FilterExpressionBuilder builder = new FilterExpressionBuilder();
            requestBuilder.filterExpression(builder.eq(META_HOTEL_ID, hotelId.trim()).build());
        }

        List<Document> matches = vectorStore.similaritySearch(requestBuilder.build());
        if (matches == null || matches.isEmpty()) {
            return List.of();
        }

        return matches.stream()
                .map(this::toRetrievedChunk)
                .toList();
    }

    @Override
    public void upsertAll(List<CatalogDocument> documents) {
        if (documents == null || documents.isEmpty()) {
            return;
        }

        List<Document> aiDocuments = documents.stream()
                .map(this::toAiDocument)
                .toList();

        // Con IDs estables, add() reemplaza el documento existente en lugar de duplicarlo.
        vectorStore.add(aiDocuments);
    }

    private Document toAiDocument(CatalogDocument doc) {
        Map<String, Object> metadata = new HashMap<>(doc.metadata());
        metadata.put(META_DOC_ID, doc.id());
        if (doc.hotelId() != null && !doc.hotelId().isBlank()) {
            metadata.put(META_HOTEL_ID, doc.hotelId().trim());
        }
        if (doc.category() != null && !doc.category().isBlank()) {
            metadata.put(META_CATEGORY, doc.category().trim());
        }
        return new Document(storeId(doc.id()), doc.content(), metadata);
    }

    /** PgVectorStore guarda el id como UUID: se deriva uno estable a partir del id de negocio. */
    public static String storeId(String businessId) {
        return UUID.nameUUIDFromBytes(businessId.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private RetrievedChunk toRetrievedChunk(Document doc) {
        Map<String, Object> metadata = doc.getMetadata();
        String hotelId = Objects.toString(metadata.get(META_HOTEL_ID), "");
        String category = Objects.toString(metadata.get(META_CATEGORY), "");
        double score = doc.getScore() != null ? doc.getScore() : 0.0d;
        String id = Objects.toString(metadata.get(META_DOC_ID), doc.getId());
        return new RetrievedChunk(id, hotelId, category, doc.getText(), score);
    }
}