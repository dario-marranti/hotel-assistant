package com.dariomarranti.hotelassistant.adapter.out.hotelsearch;

import com.dariomarranti.hotelassistant.application.HotelSearchRejectedException;
import com.dariomarranti.hotelassistant.application.HotelSearchUnavailableException;
import com.dariomarranti.hotelassistant.domain.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class HotelSearchRestAdapterTest {

    private static final String SEARCH_URL = "http://localhost:8080/search";
    private static final String COUNT_URL = "http://localhost:8080/count?searchId=abc";
    private static final String COUNT_BODY = """
            {"searchId":"abc","search":{"hotelId":"1234aBc","checkIn":"2027-12-29",
             "checkOut":"2027-12-31","ages":[30,29,1,3]},"count":2}
            """;
    private static final SearchParams PARAMS = new SearchParams(
            "1234aBc", LocalDate.of(2027, 12, 29), LocalDate.of(2027, 12, 31), List.of(30, 29, 1, 3));

    private MockRestServiceServer server;
    private HotelSearchRestAdapter adapter;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:8080");
        server = MockRestServiceServer.bindTo(builder).build();
        adapter = new HotelSearchRestAdapter(builder.build(), 3, Duration.ZERO);
    }

    // ---------------- POST /search ----------------

    @Test
    void registersASearchWithTheDateFormatHotelSearchExpects() {
        server.expect(requestTo(SEARCH_URL))
                .andExpect(method(POST))
                .andExpect(jsonPath("$.hotelId").value("1234aBc"))
                .andExpect(jsonPath("$.checkIn").value("29/12/2027"))
                .andExpect(jsonPath("$.checkOut").value("31/12/2027"))
                .andExpect(jsonPath("$.ages[0]").value(30))
                .andRespond(withStatus(HttpStatus.ACCEPTED)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"searchId\":\"abc\"}"));

        assertThat(adapter.registerSearch(PARAMS)).isEqualTo("abc");
        server.verify();
    }

    @Test
    void mapsClientErrorsOnRegisterToRejected() {
        server.expect(requestTo(SEARCH_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> adapter.registerSearch(PARAMS))
                .isInstanceOf(HotelSearchRejectedException.class)
                .hasMessageContaining("400");
    }

    @Test
    void neverRetriesTheNonIdempotentPost() {
        server.expect(ExpectedCount.once(), requestTo(SEARCH_URL)).andRespond(withServerError());

        assertThatThrownBy(() -> adapter.registerSearch(PARAMS))
                .isInstanceOf(HotelSearchUnavailableException.class);
        server.verify();
    }

    // ---------------- GET /count ----------------

    @Test
    void returnsTheCount() {
        server.expect(requestTo(COUNT_URL)).andExpect(method(GET))
                .andRespond(withSuccess(COUNT_BODY, MediaType.APPLICATION_JSON));

        SearchCountLookupResult result = adapter.getCount("abc");

        assertThat(result).isInstanceOf(SearchCountFound.class);
        if (result instanceof SearchCountFound(var searchCount)) {
            assertThat(searchCount.count()).isEqualTo(2);
            assertThat(searchCount.hotelId()).isEqualTo("1234aBc");
            assertThat(searchCount.ages()).containsExactly(30, 29, 1, 3);
        }
    }

    @Test
    void retriesNotFoundBecauseTheCountIsStoredAsynchronously() {
        server.expect(requestTo(COUNT_URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo(COUNT_URL)).andRespond(withSuccess(COUNT_BODY, MediaType.APPLICATION_JSON));

        SearchCountLookupResult result = adapter.getCount("abc");
        assertThat(result).isInstanceOf(SearchCountFound.class);
        server.verify();
    }

    @Test
    void returnsEmptyWhenTheSearchNeverShowsUp() {
        server.expect(ExpectedCount.times(3), requestTo(COUNT_URL))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(adapter.getCount("abc")).isInstanceOf(SearchCountPending.class);
        server.verify();
    }

    @Test
    void retriesServerErrorsAndRecovers() {
        server.expect(requestTo(COUNT_URL)).andRespond(withServerError());
        server.expect(requestTo(COUNT_URL)).andRespond(withSuccess(COUNT_BODY, MediaType.APPLICATION_JSON));

        SearchCountLookupResult result = adapter.getCount("abc");
        assertThat(result).isInstanceOf(SearchCountFound.class);
        server.verify();
    }

    @Test
    void givesUpAfterTheMaximumAttemptsOnServerErrors() {
        server.expect(ExpectedCount.times(3), requestTo(COUNT_URL)).andRespond(withServerError());

        assertThatThrownBy(() -> adapter.getCount("abc"))
                .isInstanceOf(HotelSearchUnavailableException.class);
        server.verify();
    }

    @Test
    void doesNotRetryClientErrors() {
        server.expect(ExpectedCount.once(), requestTo(COUNT_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> adapter.getCount("abc"))
                .isInstanceOf(HotelSearchRejectedException.class);
        server.verify();
    }
}
