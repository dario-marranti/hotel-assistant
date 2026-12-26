package com.dariomarranti.hotelassistant.eval;

import com.dariomarranti.hotelassistant.application.HotelSearchRejectedException;
import com.dariomarranti.hotelassistant.application.HotelSearchUnavailableException;
import com.dariomarranti.hotelassistant.application.port.out.HotelSearchGateway;
import com.dariomarranti.hotelassistant.domain.SearchCountFound;
import com.dariomarranti.hotelassistant.domain.SearchCountLookupResult;
import com.dariomarranti.hotelassistant.domain.SearchCountPending;
import com.dariomarranti.hotelassistant.domain.SearchCountResult;
import com.dariomarranti.hotelassistant.domain.SearchParams;
import java.util.ArrayList;
import java.util.List;

/** hotel-search falso con comportamiento configurable por escenario; registra cada llamada. */
final class ScenarioGateway implements HotelSearchGateway {

    private final Scenario.GatewayConfig config;
    private final List<SearchParams> registerCalls = new ArrayList<>();
    private final List<String> countCalls = new ArrayList<>();

    ScenarioGateway(Scenario.GatewayConfig config) {
        this.config = config;
    }

    @Override
    public String registerSearch(SearchParams params) {
        registerCalls.add(params);
        Scenario.RegisterBehavior behavior = config.register();
        throwIfConfigured(behavior.throwsType());
        return behavior.searchId();
    }

    @Override
    public SearchCountLookupResult getCount(String searchId) {
        countCalls.add(searchId);
        Scenario.CountBehavior behavior = config.count();
        switch (behavior.mode()) {
            case "found":
                SearchParams last = registerCalls.isEmpty() ? null : registerCalls.get(registerCalls.size() - 1);
                return new SearchCountFound(new SearchCountResult(
                        searchId,
                        last == null ? "HTL01" : last.hotelId(),
                        last == null ? "29/12/2027" : last.checkIn().toString(),
                        last == null ? "31/12/2027" : last.checkOut().toString(),
                        last == null ? List.of(30, 29) : last.ages(),
                        behavior.count()));
            case "pending":
                return new SearchCountPending(searchId);
            default:
                throwIfConfigured(behavior.throwsType());
                throw new IllegalStateException("Escenario mal configurado: count.mode=" + behavior.mode());
        }
    }

    private static void throwIfConfigured(String type) {
        if ("unavailable".equals(type)) {
            throw new HotelSearchUnavailableException("hotel-search caído (simulado)", new RuntimeException("boom"));
        }
        if ("rejected".equals(type)) {
            throw new HotelSearchRejectedException("hotel-search rechazó la petición (simulado)");
        }
    }

    List<SearchParams> registerCalls() {
        return registerCalls;
    }

    List<String> countCalls() {
        return countCalls;
    }
}
