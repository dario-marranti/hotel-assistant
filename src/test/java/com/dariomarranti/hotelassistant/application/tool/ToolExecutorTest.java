package com.dariomarranti.hotelassistant.application.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dariomarranti.hotelassistant.application.port.out.HotelCatalogSearchPort;
import com.dariomarranti.hotelassistant.application.port.out.HotelCatalogSearchPort.RetrievedChunk;
import com.dariomarranti.hotelassistant.domain.ToolCall;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ToolExecutorTest {

    @Mock
    private HotelCatalogSearchPort catalogSearchPort;

    @Test
    void execute_shouldDelegateSearchHotelCatalogToPort() {
        ToolExecutor executor = new ToolExecutor(catalogSearchPort, new ObjectMapper(), 4, 0.65d);
        RetrievedChunk chunk = new RetrievedChunk(
                "doc-9", "HTL-01", "amenities", "Desayuno 07:00-10:30", 0.91d
        );
        when(catalogSearchPort.search("desayuno", "HTL-01", 2, 0.75d))
                .thenReturn(List.of(chunk));

        String argumentsJson = """
                {"query":"desayuno","hotelId":"HTL-01","topK":2,"minScore":0.75}
                """;
        ToolCall call = new ToolCall("call-1", ToolExecutor.TOOL_SEARCH_HOTEL_CATALOG, argumentsJson);

        ToolExecutionResult result = executor.execute(call);

        verify(catalogSearchPort).search("desayuno", "HTL-01", 2, 0.75d);
        assertThat(result).isInstanceOf(CatalogSearchResult.class);
        CatalogSearchResult catalogResult = (CatalogSearchResult) result;
        assertThat(catalogResult.results())
                .extracting(RetrievedChunk::id, RetrievedChunk::content)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("doc-9", "Desayuno 07:00-10:30"));
    }
}