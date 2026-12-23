package com.dariomarranti.hotelassistant;

import com.dariomarranti.hotelassistant.adapter.out.llm.OpenAiCompatibleLlmClient;
import com.dariomarranti.hotelassistant.adapter.out.vectorstore.PgVectorCatalogAdapter;
import com.dariomarranti.hotelassistant.application.ChatService;
import com.dariomarranti.hotelassistant.application.agent.HotelAssistantAgent;
import com.dariomarranti.hotelassistant.application.port.out.HotelCatalogSearchPort;
import com.dariomarranti.hotelassistant.application.port.out.HotelSearchGateway;
import com.dariomarranti.hotelassistant.application.port.out.LlmClient;
import com.dariomarranti.hotelassistant.application.tool.ToolExecutionResultSerializer;
import com.dariomarranti.hotelassistant.application.tool.ToolExecutor;
import com.dariomarranti.hotelassistant.application.workflow.SearchRegistrationWorkflow;
import com.dariomarranti.hotelassistant.domain.ToolSpec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Red de seguridad de la línea base: la aplicación tiene que poder armar todo su grafo de beans.
 * Los tests unitarios mockean sus colaboradores, así que un bean faltante (por ejemplo, el puerto del
 * catálogo o el serializador sin @Component) solo se descubría al arrancar. Sin base de datos ni Ollama:
 * VectorStore y ChatModel se reemplazan por mocks (el perfil "test" desactiva sus autoconfiguraciones).
 */
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("Application context (baseline)")
class ApplicationContextTest {

    @MockitoBean
    private VectorStore vectorStore;

    @MockitoBean
    private ChatModel chatModel;

    @Autowired
    private ApplicationContext context;

    @Test
    @DisplayName("the whole agent graph is wired")
    void contextWiresTheAgentGraph() {
        assertThat(context.getBean(ChatService.class)).isNotNull();
        assertThat(context.getBean(HotelAssistantAgent.class)).isNotNull();
        assertThat(context.getBean(SearchRegistrationWorkflow.class)).isNotNull();
        assertThat(context.getBean(ToolExecutionResultSerializer.class)).isNotNull();
        assertThat(context.getBean(HotelSearchGateway.class)).isNotNull();
        assertThat(context.getBean(HotelCatalogSearchPort.class)).isInstanceOf(PgVectorCatalogAdapter.class);
    }

    @Test
    @DisplayName("the default LLM client is the OpenAI-compatible one")
    void defaultLlmClient() {
        assertThat(context.getBean(LlmClient.class)).isInstanceOf(OpenAiCompatibleLlmClient.class);
    }

    @Test
    @DisplayName("the model is offered register_search, get_search_count and search_hotel_catalog")
    void modelSeesAllThreeTools() {
        assertThat(context.getBean(ToolExecutor.class).specs())
                .extracting(ToolSpec::name)
                .containsExactlyInAnyOrder("register_search", "get_search_count", "search_hotel_catalog");
    }
}
