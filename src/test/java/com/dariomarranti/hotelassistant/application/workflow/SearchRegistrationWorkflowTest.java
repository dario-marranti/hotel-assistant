package com.dariomarranti.hotelassistant.application.workflow;

import com.dariomarranti.hotelassistant.application.HotelSearchRejectedException;
import com.dariomarranti.hotelassistant.application.HotelSearchUnavailableException;
import com.dariomarranti.hotelassistant.application.port.out.HotelSearchGateway;
import com.dariomarranti.hotelassistant.application.tool.*;
import com.dariomarranti.hotelassistant.domain.SearchCountFound;
import com.dariomarranti.hotelassistant.domain.SearchCountPending;
import com.dariomarranti.hotelassistant.domain.SearchCountResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SearchRegistrationWorkflowTest {

    private HotelSearchGateway hotelSearchGateway;
    private SearchRegistrationWorkflow workflow;

    @BeforeEach
    void setUp() {
        hotelSearchGateway = mock(HotelSearchGateway.class);
        workflow = new SearchRegistrationWorkflow(hotelSearchGateway);
    }

    @Test
    void returnsCountWhenSearchIsFound() throws Exception {
        // Given
        String searchId = UUID.randomUUID().toString();

        SearchCountResult search = new SearchCountResult(
                searchId,
                "HOTEL123",
                "29/12/2027",
                "31/12/2027",
                List.of(30, 29, 1, 3),
                125L
        );

        when(hotelSearchGateway.getCount(searchId))
                .thenReturn(new SearchCountFound(search));

        // When
        ToolExecutionResult result = workflow.execute(searchId);

        // Then
        assertEquals(new SearchCountFoundResult(search), result);

        verify(hotelSearchGateway, times(1)).getCount(searchId);
        verifyNoMoreInteractions(hotelSearchGateway);
    }

    @Test
    void returnsPendingWhenSearchIsNotYetAvailable() throws Exception {
// Given
        String searchId = UUID.randomUUID().toString();

        when(hotelSearchGateway.getCount(searchId))
                .thenReturn(new SearchCountPending(searchId));

// When
        ToolExecutionResult result = workflow.execute(searchId);

// Then
        assertEquals(new SearchCountPendingResult(searchId), result);

        verify(hotelSearchGateway, times(1)).getCount(searchId);
        verifyNoMoreInteractions(hotelSearchGateway);

    }
    @Test
    void returnsUnavailableFailureWhenServiceIsUnavailable() throws Exception {
        // Given
        String searchId = UUID.randomUUID().toString();

        when(hotelSearchGateway.getCount(searchId))
                .thenThrow(mock(HotelSearchUnavailableException.class));

        // When
        ToolExecutionResult result = workflow.execute(searchId);

        // Then
        assertInstanceOf(ToolExecutionFailure.class, result);

        ToolExecutionFailure failure = (ToolExecutionFailure) result;

        assertEquals("get_search_count", failure.toolName());
        assertEquals(ToolFailureType.UNAVAILABLE, failure.failureType());

        verify(hotelSearchGateway, times(1)).getCount(searchId);
        verifyNoMoreInteractions(hotelSearchGateway);
    }

    @Test
    void returnsRejectedFailureWhenServiceRejectsRequest() throws Exception {
        // Given
        String searchId = UUID.randomUUID().toString();

        when(hotelSearchGateway.getCount(searchId))
                .thenThrow(mock(HotelSearchRejectedException.class));

        // When
        ToolExecutionResult result = workflow.execute(searchId);

        // Then
        assertInstanceOf(ToolExecutionFailure.class, result);

        ToolExecutionFailure failure = (ToolExecutionFailure) result;

        assertEquals("get_search_count", failure.toolName());
        assertEquals(ToolFailureType.REJECTED, failure.failureType());

        verify(hotelSearchGateway, times(1)).getCount(searchId);
        verifyNoMoreInteractions(hotelSearchGateway);
    }
}