package com.dariomarranti.hotelassistant;

import com.dariomarranti.hotelassistant.application.agent.HotelAssistantAgent;
import com.dariomarranti.hotelassistant.application.port.out.HotelCatalogSearchPort;
import com.dariomarranti.hotelassistant.application.port.out.LlmClient;
import com.dariomarranti.hotelassistant.application.tool.ToolExecutor;
import com.dariomarranti.hotelassistant.domain.ToolSpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifica que el contexto arranca sin red (perfil "test": sin Postgres ni Ollama) y que el cableado
 * de beans queda completo: las tres herramientas, el agente, el cliente LLM y el catálogo.
 */
@SpringBootTest
@ActiveProfiles("test")
class HotelAssistantApplicationTest {

    @Autowired
    private HotelAssistantAgent agent;

    @Autowired
    private ToolExecutor toolExecutor;

    @Autowired
    private LlmClient llmClient;

    @Autowired
    private HotelCatalogSearchPort catalog;

    @Test
    void contextWiresTheAgentWithAllThreeTools() {
        assertThat(agent).isNotNull();
        assertThat(llmClient).isNotNull();
        assertThat(catalog).isNotNull();
        assertThat(toolExecutor.specs())
                .extracting(ToolSpec::name)
                .containsExactly("register_search", "get_search_count", "search_hotel_catalog");
    }
}
