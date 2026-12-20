package com.dariomarranti.hotelassistant.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dariomarranti.hotelassistant.adapter.out.vectorstore.PgVectorCatalogAdapter;
import com.dariomarranti.hotelassistant.domain.CatalogDocument;
import com.dariomarranti.hotelassistant.domain.RetrievedChunk;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

@ExtendWith(MockitoExtension.class)
class PgVectorCatalogAdapterTest {

    @Mock
    private VectorStore vectorStore;

    @Captor
    private ArgumentCaptor<SearchRequest> searchRequestCaptor;

    @Captor
    private ArgumentCaptor<List<Document>> documentsCaptor;

    private PgVectorCatalogAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new PgVectorCatalogAdapter(vectorStore, 4, 0.65d);
    }

    @Test
    void search_shouldFilterByHotelIdAndMapChunks() {
        Document doc = new Document(
                "doc-1",
                "Check-in desde las 15:00 con DNI.",
                Map.of("hotelId", "HTL-01", "category", "policy")
        );
        doc.getMetadata().put("distance", 0.12d);
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(doc));

        List<RetrievedChunk> result = adapter.search("horario check-in", "HTL-01", 3, 0.70d);

        verify(vectorStore).similaritySearch(searchRequestCaptor.capture());
        SearchRequest captured = searchRequestCaptor.getValue();
        assertThat(captured.getQuery()).isEqualTo("horario check-in");
        assertThat(captured.getTopK()).isEqualTo(3);
        assertThat(captured.getSimilarityThreshold()).isEqualTo(0.70d);
        assertThat(captured.getFilterExpression()).isNotNull();

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().documentId()).isEqualTo("doc-1");
        assertThat(result.getFirst().hotelId()).isEqualTo("HTL-01");
        assertThat(result.getFirst().category()).isEqualTo("policy");
        assertThat(result.getFirst().content()).contains("15:00");
    }

    @Test
    void search_shouldReturnEmptyListWithoutCallingStoreWhenQueryIsBlank() {
        List<RetrievedChunk> result = adapter.search("   ", "HTL-01", 4, 0.65d);

        assertThat(result).isEmpty();
        verify(vectorStore, never()).similaritySearch(any(SearchRequest.class));
    }

    @Test
    void upsertAll_shouldPreserveStableIdsAndMetadata() {
        List<CatalogDocument> input = List.of(
                new CatalogDocument("faq-cancel", "HTL-01", "faq", "Cancelación gratis hasta 24h antes.", Map.of()),
                new CatalogDocument("spa-hours", "HTL-02", "amenities", "Spa abierto de 08:00 a 21:00.", Map.of())
        );

        adapter.upsertAll(input);

        verify(vectorStore).add(documentsCaptor.capture());
        List<Document> sent = documentsCaptor.getValue();
        assertThat(sent).hasSize(2);
        assertThat(sent).extracting(Document::getId).containsExactly("faq-cancel", "spa-hours");
        assertThat(sent.getFirst().getMetadata())
                .containsEntry("hotelId", "HTL-01")
                .containsEntry("category", "faq");
    }

    @Test
    void upsertAll_shouldIgnoreEmptyList() {
        adapter.upsertAll(List.of());

        verify(vectorStore, never()).add(any());
    }
}