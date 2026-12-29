package com.dariomarranti.hotelassistant.config;

import com.dariomarranti.hotelassistant.application.ChatService;
import com.dariomarranti.hotelassistant.application.agent.HotelAssistantAgent;
import com.dariomarranti.hotelassistant.application.port.out.HotelCatalogSearchPort;
import com.dariomarranti.hotelassistant.application.port.out.HotelSearchGateway;
import com.dariomarranti.hotelassistant.application.port.out.LlmClient;
import com.dariomarranti.hotelassistant.application.tool.ToolExecutionResultSerializer;
import com.dariomarranti.hotelassistant.application.tool.ToolExecutor;
import com.dariomarranti.hotelassistant.application.workflow.SearchCountWorkflow;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Raíz de composición: único lugar donde se arma la capa de aplicación. Las clases de {@code application} no
 * conocen a Spring (lo verifica ArchitectureTest); acá se les pasan sus colaboradores y su configuración.
 */
@Configuration
public class ApplicationConfig {

    @Bean
    ToolExecutionResultSerializer toolExecutionResultSerializer(ObjectMapper objectMapper) {
        return new ToolExecutionResultSerializer(objectMapper);
    }

    @Bean
    ToolExecutor toolExecutor(
            HotelSearchGateway hotelSearchGateway,
            HotelCatalogSearchPort catalog,
            ObjectMapper objectMapper,
            @Value("${assistant.rag.top-k:4}") int catalogTopK,
            @Value("${assistant.rag.min-score:0.55}") double catalogMinScore) {
        return new ToolExecutor(hotelSearchGateway, catalog, objectMapper, catalogTopK, catalogMinScore);
    }

    @Bean
    SearchCountWorkflow searchCountWorkflow(HotelSearchGateway hotelSearchGateway) {
        return new SearchCountWorkflow(hotelSearchGateway);
    }

    @Bean
    HotelAssistantAgent hotelAssistantAgent(
            LlmClient llmClient,
            ToolExecutor toolExecutor,
            ToolExecutionResultSerializer resultSerializer,
            Clock clock) {
        return new HotelAssistantAgent(llmClient, toolExecutor, resultSerializer, clock);
    }

    @Bean
    ChatService chatService(HotelAssistantAgent agent, SearchCountWorkflow searchCountWorkflow) {
        return new ChatService(agent, searchCountWorkflow);
    }
}
