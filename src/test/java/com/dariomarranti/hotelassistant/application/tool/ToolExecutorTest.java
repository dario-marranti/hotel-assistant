package com.dariomarranti.hotelassistant.application.tool;

import com.dariomarranti.hotelassistant.application.HotelSearchRejectedException;
import com.dariomarranti.hotelassistant.application.HotelSearchUnavailableException;
import com.dariomarranti.hotelassistant.application.port.out.HotelCatalogSearchPort;
import com.dariomarranti.hotelassistant.domain.RetrievedChunk;
import com.dariomarranti.hotelassistant.application.port.out.HotelSearchGateway;
import com.dariomarranti.hotelassistant.domain.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ToolExecutorTest {

    private static final String SEARCH_ID = "a3f1c2d4-5e6f-7890-abcd-ef1234567890";

    private final ObjectMapper mapper = new ObjectMapper();
    private final HotelSearchGateway gateway = mock(HotelSearchGateway.class);
    private final HotelCatalogSearchPort catalog = mock(HotelCatalogSearchPort.class);
    private final ToolExecutor executor = new ToolExecutor(gateway, catalog, mapper, 4, 0.65d);

    private ToolExecutionResult run(String tool, String argumentsJson) {
        return executor.execute(new ToolCall("call_1", tool, argumentsJson));
    }

    private static String registerArgs(String hotelId, String checkIn, String checkOut, String agesJson) {
        return "{\"hotelId\":\"%s\",\"checkIn\":\"%s\",\"checkOut\":\"%s\",\"ages\":%s}"
                .formatted(hotelId, checkIn, checkOut, agesJson);
    }

    // ---------------- register_search ----------------

    @Test
    void registersAValidSearch() {
        when(gateway.registerSearch(any())).thenReturn(SEARCH_ID);

        ToolExecutionResult result = run(
                "register_search",
                registerArgs("1234aBc", "29/12/2027", "31/12/2027", "[30,29,1,3]")
        );

        assertThat(result).isInstanceOf(RegisterSearchResult.class);

        RegisterSearchResult registerResult = (RegisterSearchResult) result;
        assertThat(registerResult.searchId()).isEqualTo(SEARCH_ID);

        ArgumentCaptor<SearchParams> captor = ArgumentCaptor.forClass(SearchParams.class);
        verify(gateway).registerSearch(captor.capture());

        assertThat(captor.getValue().hotelId()).isEqualTo("1234aBc");
        assertThat(captor.getValue().checkIn()).isEqualTo(LocalDate.of(2027, 12, 29));
        assertThat(captor.getValue().checkOut()).isEqualTo(LocalDate.of(2027, 12, 31));
        assertThat(captor.getValue().ages()).containsExactly(30, 29, 1, 3);
    }

    @Test
    void rejectsNonAlphanumericHotelIds() {
        ToolExecutionResult result = run(
                "register_search",
                registerArgs("abc-1", "29/12/2027", "31/12/2027", "[30]")
        );

        assertThat(result).isInstanceOf(ToolExecutionFailure.class);

        ToolExecutionFailure failure = (ToolExecutionFailure) result;

        assertThat(failure.failureType()).isEqualTo(ToolFailureType.INVALID_ARGUMENTS);
        assertThat(failure.message()).contains("alfanumérico");

        verifyNoInteractions(gateway);
    }

    @Test
    void rejectsDatesInTheWrongFormat() {
        ToolExecutionResult result = run(
                "register_search",
                registerArgs("1234aBc", "2027-12-29", "31/12/2027", "[30]")
        );

        assertThat(result).isInstanceOf(ToolExecutionFailure.class);

        ToolExecutionFailure failure = (ToolExecutionFailure) result;

        assertThat(failure.failureType()).isEqualTo(ToolFailureType.INVALID_ARGUMENTS);
        assertThat(failure.message()).contains("dd/MM/yyyy");

        verifyNoInteractions(gateway);
    }

    @Test
    void rejectsImpossibleDates() {
        ToolExecutionResult result = run(
                "register_search",
                registerArgs("1234aBc", "31/02/2027", "01/03/2027", "[30]")
        );

        assertThat(result).isInstanceOf(ToolExecutionFailure.class);

        ToolExecutionFailure failure = (ToolExecutionFailure) result;

        assertThat(failure.failureType()).isEqualTo(ToolFailureType.INVALID_ARGUMENTS);
        assertThat(failure.message()).contains("checkIn");

        verifyNoInteractions(gateway);
    }

    @Test
    void rejectsCheckInNotBeforeCheckOut() {
        ToolExecutionResult result = run(
                "register_search",
                registerArgs("1234aBc", "31/12/2027", "31/12/2027", "[30]")
        );

        assertThat(result).isInstanceOf(ToolExecutionFailure.class);

        ToolExecutionFailure failure = (ToolExecutionFailure) result;

        assertThat(failure.failureType()).isEqualTo(ToolFailureType.INVALID_ARGUMENTS);
        assertThat(failure.message()).contains("anterior");

        verifyNoInteractions(gateway);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[]",
            "[-1]",
            "[121]",
            "[30.5]",
            "[\"treinta\"]",
            "[\"-1\"]",
            "\"x\"",
            "\"\"",
            "{}",
            "null"
    })
    void rejectsInvalidAges(String agesJson) {
        ToolExecutionResult result = run(
                "register_search",
                registerArgs("1234aBc", "29/12/2027", "31/12/2027", agesJson)
        );

        assertThat(result).isInstanceOf(ToolExecutionFailure.class);

        ToolExecutionFailure failure = (ToolExecutionFailure) result;

        assertThat(failure.failureType()).isEqualTo(ToolFailureType.INVALID_ARGUMENTS);
        assertThat(failure.message()).isNotBlank();

        verifyNoInteractions(gateway);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[\"30\",\"29\",\"1\",\"3\"]",
            "\"[30, 29, 1, 3]\"",
            "\"30,29,1,3\"",
            "\"30 29 1 3\""
    })
    void acceptsUnambiguousAgeFormatsThatSmallModelsOftenProduce(String agesJson) {
        when(gateway.registerSearch(any())).thenReturn(SEARCH_ID);

        ToolExecutionResult result = run(
                "register_search",
                registerArgs("1234aBc", "29/12/2027", "31/12/2027", agesJson)
        );

        assertThat(result).isInstanceOf(RegisterSearchResult.class);

        RegisterSearchResult registerResult = (RegisterSearchResult) result;
        assertThat(registerResult.searchId()).isEqualTo(SEARCH_ID);

        ArgumentCaptor<SearchParams> captor = ArgumentCaptor.forClass(SearchParams.class);
        verify(gateway).registerSearch(captor.capture());

        assertThat(captor.getValue().ages()).containsExactly(30, 29, 1, 3);
    }

    @Test
    void explainsTheExpectedAgesFormatWithAnExample() {
        ToolExecutionResult result = run(
                "register_search",
                """
                {
                    "hotelId": "1234aBc",
                    "checkIn": "29/12/2027",
                    "checkOut": "31/12/2027"
                }
                """
        );

        assertThat(result).isInstanceOf(ToolExecutionFailure.class);

        ToolExecutionFailure failure = (ToolExecutionFailure) result;

        assertThat(failure.failureType()).isEqualTo(ToolFailureType.INVALID_ARGUMENTS);
        assertThat(failure.message()).contains("por ejemplo [30, 29, 1, 3]");

        verifyNoInteractions(gateway);
    }

    @Test
    void rejectsMoreGuestsThanTheLimit() {
        String tooMany = "[" + "1,".repeat(ToolExecutor.MAX_GUESTS) + "1]";

        ToolExecutionResult result = run(
                "register_search",
                registerArgs("1234aBc", "29/12/2027", "31/12/2027", tooMany)
        );

        assertThat(result).isInstanceOf(ToolExecutionFailure.class);

        ToolExecutionFailure failure = (ToolExecutionFailure) result;

        assertThat(failure.failureType()).isEqualTo(ToolFailureType.INVALID_ARGUMENTS);
        assertThat(failure.message()).contains("máximo");

        verifyNoInteractions(gateway);
    }

    @Test
    void acceptsExactlyTheMaximumNumberOfGuests() {
        String maximumAges = "[" + "1,".repeat(ToolExecutor.MAX_GUESTS - 1) + "1]";

        when(gateway.registerSearch(any())).thenReturn(SEARCH_ID);

        ToolExecutionResult result = run(
                "register_search",
                registerArgs("1234aBc", "29/12/2027", "31/12/2027", maximumAges)
        );

        assertThat(result).isInstanceOf(RegisterSearchResult.class);

        RegisterSearchResult registerResult = (RegisterSearchResult) result;
        assertThat(registerResult.searchId()).isEqualTo(SEARCH_ID);

        ArgumentCaptor<SearchParams> captor = ArgumentCaptor.forClass(SearchParams.class);
        verify(gateway).registerSearch(captor.capture());

        assertThat(captor.getValue().ages()).hasSize(ToolExecutor.MAX_GUESTS);
    }

    @Test
    void rejectsMissingFields() {
        ToolExecutionResult result = run(
                "register_search",
                "{\"hotelId\":\"1234aBc\"}"
        );

        assertThat(result).isInstanceOf(ToolExecutionFailure.class);

        ToolExecutionFailure failure = (ToolExecutionFailure) result;

        assertThat(failure.failureType()).isEqualTo(ToolFailureType.INVALID_ARGUMENTS);
        assertThat(failure.message()).contains("checkIn");

        verifyNoInteractions(gateway);
    }

    @Test
    void rejectsMalformedJsonArguments() {
        ToolExecutionResult result = run(
                "register_search",
                "{no es json"
        );

        assertThat(result).isInstanceOf(ToolExecutionFailure.class);

        ToolExecutionFailure failure = (ToolExecutionFailure) result;

        assertThat(failure.failureType()).isEqualTo(ToolFailureType.INVALID_ARGUMENTS);
        assertThat(failure.message()).contains("JSON válido");

        verifyNoInteractions(gateway);
    }

    @Test
    void rejectsArgumentsThatAreNotAnObject() {
        ToolExecutionResult result = run(
                "register_search",
                "[1,2]"
        );

        assertThat(result).isInstanceOf(ToolExecutionFailure.class);

        ToolExecutionFailure failure = (ToolExecutionFailure) result;

        assertThat(failure.failureType()).isEqualTo(ToolFailureType.INVALID_ARGUMENTS);
        assertThat(failure.message()).contains("objeto JSON");

        verifyNoInteractions(gateway);
    }

    @Test
    void reportsRejectionsFromHotelSearchToTheModel() {
        when(gateway.registerSearch(any()))
                .thenThrow(new HotelSearchRejectedException("rechazada (HTTP 400)"));

        ToolExecutionResult result = run(
                "register_search",
                registerArgs("1234aBc", "29/12/2027", "31/12/2027", "[30]")
        );

        assertThat(result).isInstanceOf(ToolExecutionFailure.class);

        ToolExecutionFailure failure = (ToolExecutionFailure) result;

        assertThat(failure.failureType()).isEqualTo(ToolFailureType.REJECTED);
        assertThat(failure.message()).contains("HTTP 400");
    }

    @Test
    void hidesInfrastructureDetailsWhenHotelSearchIsDown() {
        when(gateway.registerSearch(any()))
                .thenThrow(new HotelSearchUnavailableException(
                        "connect refused a 10.0.0.5", null
                ));

        ToolExecutionResult result = run(
                "register_search",
                registerArgs("1234aBc", "29/12/2027", "31/12/2027", "[30]")
        );

        assertThat(result).isInstanceOf(ToolExecutionFailure.class);

        ToolExecutionFailure failure = (ToolExecutionFailure) result;

        assertThat(failure.failureType()).isEqualTo(ToolFailureType.UNAVAILABLE);
        assertThat(failure.message())
                .contains("no está disponible")
                .doesNotContain("10.0.0.5");
    }

    // ---------------- get_search_count ----------------

    @Test
    void returnsTheSearchCount() {
        SearchCountResult searchCountResult = new SearchCountResult(
                SEARCH_ID,
                "1234aBc",
                "2027-12-29",
                "2027-12-31",
                List.of(30, 29, 1, 3),
                3
        );

        when(gateway.getCount(SEARCH_ID)).thenReturn(new SearchCountFound(searchCountResult));

        ToolExecutionResult result = run(
                "get_search_count",
                "{\"searchId\":\"" + SEARCH_ID + "\"}"
        );

        assertThat(result).isInstanceOf(SearchCountFoundResult.class);

        SearchCountFoundResult found = (SearchCountFoundResult) result;

        assertThat(found.search().count()).isEqualTo(3);
        assertThat(found.search().hotelId()).isEqualTo("1234aBc");
        assertThat(found.search().ages()).containsExactly(30, 29, 1, 3);
    }

    @Test
    void reportsPendingWhenSearchCountIsNotYetAvailable() {
        // Given
        when(gateway.getCount(SEARCH_ID))
                .thenReturn(new SearchCountPending(SEARCH_ID));

        // When
        ToolExecutionResult result = run(
                "get_search_count",
                "{\"searchId\":\"" + SEARCH_ID + "\"}"
        );

        // Then
        assertThat(result).isInstanceOf(SearchCountPendingResult.class);

        SearchCountPendingResult pending = (SearchCountPendingResult) result;

        assertThat(pending.status()).isEqualTo("pending");
        assertThat(pending.searchId()).isEqualTo(SEARCH_ID);

        verify(gateway).getCount(SEARCH_ID);
        verifyNoMoreInteractions(gateway);
    }
    @Test
    void rejectsSearchIdsThatAreNotUuids() {
        ToolExecutionResult result = run(
                "get_search_count",
                "{\"searchId\":\"abc\"}"
        );

        assertThat(result).isInstanceOf(ToolExecutionFailure.class);

        ToolExecutionFailure failure = (ToolExecutionFailure) result;

        assertThat(failure.failureType()).isEqualTo(ToolFailureType.INVALID_ARGUMENTS);
        assertThat(failure.message()).contains("UUID");

        verifyNoInteractions(gateway);
    }

    // ---------------- general ----------------

    @Test
    void rejectsUnknownTools() {
        ToolExecutionResult result = run("borrar_todo", "{}");

        assertThat(result).isInstanceOf(ToolExecutionFailure.class);

        ToolExecutionFailure failure = (ToolExecutionFailure) result;

        assertThat(failure.failureType()).isEqualTo(ToolFailureType.UNKNOWN_TOOL);
        assertThat(failure.message()).contains("desconocida");

        verifyNoInteractions(gateway);
    }

    @Test
    void exposesTheThreeToolSpecsWithRequiredFields() {
        assertThat(executor.specs())
                .extracting(ToolSpec::name)
                .containsExactly("register_search", "get_search_count", "search_hotel_catalog");
        assertThat(executor.specs()).allSatisfy(spec -> assertThat(spec.parameters()).containsKey("required"));
    }

    // ---------------- search_hotel_catalog ----------------

    @Test
    void searchesTheCatalogWithTheConfiguredDefaults() {
        RetrievedChunk chunk = new RetrievedChunk("doc-9", "HTL01", "amenities", "Desayuno 07:00-10:30", 0.91d);
        when(catalog.search("desayuno", "HTL01", 4, 0.65d)).thenReturn(List.of(chunk));

        ToolExecutionResult result = run("search_hotel_catalog", "{\"query\":\"desayuno\",\"hotelId\":\"HTL01\"}");

        assertThat(result).isEqualTo(new CatalogSearchResult("desayuno", "HTL01", List.of(chunk)));
        verifyNoInteractions(gateway);
    }

    @Test
    void searchesAcrossHotelsWhenNoHotelIdIsGiven() {
        when(catalog.search("mascotas", null, 4, 0.65d)).thenReturn(List.of());

        ToolExecutionResult result = run("search_hotel_catalog", "{\"query\":\"mascotas\"}");

        assertThat(result).isEqualTo(new CatalogSearchResult("mascotas", null, List.of()));
    }

    @Test
    void ignoresTopKAndMinScoreChosenByTheModel() {
        when(catalog.search("spa", null, 4, 0.65d)).thenReturn(List.of());

        run("search_hotel_catalog", "{\"query\":\"spa\",\"topK\":500,\"minScore\":0.01}");

        verify(catalog).search("spa", null, 4, 0.65d);
    }

    @Test
    void rejectsACatalogSearchWithoutQuery() {
        ToolExecutionResult result = run("search_hotel_catalog", "{\"hotelId\":\"HTL01\"}");

        assertThat(result).isInstanceOf(ToolExecutionFailure.class);
        assertThat(((ToolExecutionFailure) result).failureType()).isEqualTo(ToolFailureType.INVALID_ARGUMENTS);
        verifyNoInteractions(catalog);
    }

    @Test
    void rejectsANonAlphanumericHotelIdInTheCatalogSearch() {
        ToolExecutionResult result = run("search_hotel_catalog", "{\"query\":\"spa\",\"hotelId\":\"HTL-01\"}");

        assertThat(result).isInstanceOf(ToolExecutionFailure.class);
        assertThat(((ToolExecutionFailure) result).message()).contains("alfanumérico");
        verifyNoInteractions(catalog);
    }

    @Test
    void reportsTheCatalogAsUnavailableWithoutLeakingInternalDetails() {
        when(catalog.search(any(), any(), anyInt(), anyDouble()))
                .thenThrow(new IllegalStateException("jdbc:postgresql://db:5432 connection refused"));

        ToolExecutionResult result = run("search_hotel_catalog", "{\"query\":\"spa\"}");

        assertThat(result).isInstanceOf(ToolExecutionFailure.class);

        ToolExecutionFailure failure = (ToolExecutionFailure) result;

        assertThat(failure.failureType()).isEqualTo(ToolFailureType.UNAVAILABLE);
        assertThat(failure.message()).doesNotContain("jdbc");
    }
}
