package com.dariomarranti.hotelassistant.adapter.out.vectorstore;

import com.dariomarranti.hotelassistant.application.port.out.HotelCatalogSearchPort;
import com.dariomarranti.hotelassistant.domain.CatalogDocument;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class CatalogSeederTest {

    private static final String ONE_DOCUMENT =
            "[{\"id\":\"a\",\"hotelId\":\"HTL01\",\"category\":\"policy\",\"content\":\"Texto\"}]";

    private final HotelCatalogSearchPort catalog = mock(HotelCatalogSearchPort.class);
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void loadsDocumentsFromJsonIntoThePort() {
        CatalogSeeder seeder = new CatalogSeeder(catalog, mapper,
                new ByteArrayResource(ONE_DOCUMENT.getBytes(StandardCharsets.UTF_8)));

        int loaded = seeder.seed();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<CatalogDocument>> captor = ArgumentCaptor.forClass(List.class);
        verify(catalog).upsertAll(captor.capture());
        assertThat(loaded).isEqualTo(1);
        assertThat(captor.getValue()).containsExactly(new CatalogDocument("a", "HTL01", "policy", "Texto", Map.of()));
    }

    @Test
    void returnsZeroInsteadOfFailingWhenTheStoreIsDown() {
        doThrow(new IllegalStateException("db down")).when(catalog).upsertAll(any());
        CatalogSeeder seeder = new CatalogSeeder(catalog, mapper,
                new ByteArrayResource(ONE_DOCUMENT.getBytes(StandardCharsets.UTF_8)));

        assertThat(seeder.seed()).isZero();
    }

    @Test
    void bundledCatalogIsValid() {
        CatalogSeeder seeder = new CatalogSeeder(catalog, mapper, new ClassPathResource("catalog/hotels.json"));

        assertThat(seeder.seed()).isPositive();
    }
}
