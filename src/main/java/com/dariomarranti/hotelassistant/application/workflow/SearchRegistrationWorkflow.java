package com.dariomarranti.hotelassistant.application.workflow;

import com.dariomarranti.hotelassistant.application.HotelSearchRejectedException;
import com.dariomarranti.hotelassistant.application.HotelSearchUnavailableException;
import com.dariomarranti.hotelassistant.application.port.out.HotelSearchGateway;
import com.dariomarranti.hotelassistant.application.tool.*;
import com.dariomarranti.hotelassistant.domain.SearchCountFound;
import com.dariomarranti.hotelassistant.domain.SearchCountLookupResult;
import com.dariomarranti.hotelassistant.domain.SearchCountPending;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class SearchRegistrationWorkflow {

    private static final Logger log =
            LoggerFactory.getLogger(SearchRegistrationWorkflow.class);

    private final HotelSearchGateway hotelSearchGateway;

    public SearchRegistrationWorkflow(HotelSearchGateway hotelSearchGateway) {
        this.hotelSearchGateway = hotelSearchGateway;
    }

    public ToolExecutionResult execute(String searchId) {

        try {
            SearchCountLookupResult result = hotelSearchGateway.getCount(searchId);

            if (result instanceof SearchCountFound found) {
                return new SearchCountFoundResult(found.search());
            }

            if (result instanceof SearchCountPending pending) {
                return new SearchCountPendingResult(pending.searchId());
            }

            throw new IllegalStateException(
                    "Tipo de resultado no soportado: " + result.getClass().getName()
            );

        } catch (HotelSearchUnavailableException e) {

            log.warn("workflow_tool_error name=get_search_count failureType=UNAVAILABLE");

            return new ToolExecutionFailure(
                    "get_search_count",
                    ToolFailureType.UNAVAILABLE,
                    "El servicio de búsqueda no está disponible."
            );

        } catch (HotelSearchRejectedException e) {

            log.warn("workflow_tool_error name=get_search_count failureType=REJECTED");

            return new ToolExecutionFailure(
                    "get_search_count",
                    ToolFailureType.REJECTED,
                    "El servicio de búsqueda rechazó la consulta."
            );
        }
    }
}