package com.dariomarranti.hotelassistant.application.workflow;

import com.dariomarranti.hotelassistant.application.HotelSearchRejectedException;
import com.dariomarranti.hotelassistant.application.HotelSearchUnavailableException;
import com.dariomarranti.hotelassistant.application.port.out.HotelSearchGateway;
import com.dariomarranti.hotelassistant.application.tool.CountLookupMapper;
import com.dariomarranti.hotelassistant.application.tool.ToolExecutionFailure;
import com.dariomarranti.hotelassistant.application.tool.ToolExecutionResult;
import com.dariomarranti.hotelassistant.application.tool.ToolExecutor;
import com.dariomarranti.hotelassistant.application.tool.ToolFailureType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Paso determinístico posterior al registro de una búsqueda: consulta el conteo sin pasar por el
 * modelo, para que el searchId nunca dependa de lo que el LLM decida pedir.
 */
@Component
public class SearchCountWorkflow {

    private static final Logger log = LoggerFactory.getLogger(SearchCountWorkflow.class);

    private final HotelSearchGateway hotelSearchGateway;

    public SearchCountWorkflow(HotelSearchGateway hotelSearchGateway) {
        this.hotelSearchGateway = hotelSearchGateway;
    }

    public ToolExecutionResult execute(String searchId) {
        try {
            return CountLookupMapper.toToolResult(hotelSearchGateway.getCount(searchId));

        } catch (HotelSearchUnavailableException e) {
            log.warn("workflow_tool_error name={} failureType=UNAVAILABLE", ToolExecutor.GET_SEARCH_COUNT);
            return new ToolExecutionFailure(
                    ToolExecutor.GET_SEARCH_COUNT,
                    ToolFailureType.UNAVAILABLE,
                    "El servicio de búsqueda no está disponible.");

        } catch (HotelSearchRejectedException e) {
            log.warn("workflow_tool_error name={} failureType=REJECTED", ToolExecutor.GET_SEARCH_COUNT);
            return new ToolExecutionFailure(
                    ToolExecutor.GET_SEARCH_COUNT,
                    ToolFailureType.REJECTED,
                    "El servicio de búsqueda rechazó la consulta.");
        }
    }
}
