package com.dariomarranti.hotelassistant.adapter.out.llm.springai;

import com.dariomarranti.hotelassistant.application.LlmUnavailableException;
import com.dariomarranti.hotelassistant.application.port.out.LlmClient;
import com.dariomarranti.hotelassistant.application.port.out.LlmReply;
import com.dariomarranti.hotelassistant.domain.ChatMessage;
import com.dariomarranti.hotelassistant.domain.ToolCall;
import com.dariomarranti.hotelassistant.domain.ToolSpec;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.List;
import java.util.Objects;

public class SpringAiLlmAdapter implements LlmClient {

    private final ChatModel chatModel;
    private final SpringAiMessageMapper messageMapper;
    private final SpringAiToolMapper toolMapper;
    private final ChatOptions defaultOptions;

    public SpringAiLlmAdapter(
            ChatModel chatModel,
            SpringAiMessageMapper messageMapper,
            SpringAiToolMapper toolMapper,
            ChatOptions defaultOptions) {
        this.chatModel = Objects.requireNonNull(chatModel, "chatModel no puede ser null");
        this.messageMapper = Objects.requireNonNull(messageMapper, "messageMapper no puede ser null");
        this.toolMapper = Objects.requireNonNull(toolMapper, "toolMapper no puede ser null");
        this.defaultOptions = Objects.requireNonNull(defaultOptions, "defaultOptions no puede ser null");
    }

    @Override
    public LlmReply complete(
            String systemPrompt,
            List<ChatMessage> messages,
            List<ToolSpec> tools) {

        List<Message> springMessages = messageMapper.toSpringMessages(systemPrompt, messages);
        ChatOptions requestOptions = buildOptions(tools);

        ChatResponse response;
        try {
            response = chatModel.call(new Prompt(springMessages, requestOptions));
        } catch (RuntimeException e) {
            throw new LlmUnavailableException("Falló la llamada al proveedor de LLM", e);
        }

        if (response == null || response.getResult() == null) {
            throw new LlmUnavailableException("Respuesta vacía del proveedor de LLM", null);
        }

        Generation result = response.getResult();
        AssistantMessage output = result.getOutput();

        String text = output != null && output.getText() != null ? output.getText() : "";
        List<ToolCall> toolCalls = mapToolCalls(output);

        Usage usage = extractUsage(response.getMetadata());
        int inputTokens = safeInt(usage != null ? usage.getPromptTokens() : null);
        int outputTokens = safeInt(usage != null ? usage.getCompletionTokens() : null);

        return new LlmReply(text, toolCalls, inputTokens, outputTokens);
    }

    private ChatOptions buildOptions(List<ToolSpec> tools) {
        ChatOptions options = defaultOptions.copy();
        if (options instanceof ToolCallingChatOptions toolOptions) {
            toolOptions.setInternalToolExecutionEnabled(false);

            List<ToolDefinition> definitions = toolMapper.toToolDefinitions(tools);
            if (!definitions.isEmpty()) {
                List<ToolCallback> callbacks = definitions.stream()
                        .map(this::schemaOnlyCallback)
                        .toList();
                toolOptions.setToolCallbacks(callbacks);
            }
        }
        return options;
    }

    private ToolCallback schemaOnlyCallback(ToolDefinition definition) {
        return new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return definition;
            }

            @Override
            public String call(String toolInput) {
                throw new UnsupportedOperationException(
                        "La ejecución de herramientas es manual y la controla HotelAssistantAgent: "
                                + definition.name()
                );
            }
        };
    }

    private List<ToolCall> mapToolCalls(AssistantMessage output) {
        if (output == null || output.getToolCalls() == null || output.getToolCalls().isEmpty()) {
            return List.of();
        }
        return output.getToolCalls().stream()
                .map(tc -> new ToolCall(tc.id(), tc.name(), tc.arguments()))
                .toList();
    }

    private Usage extractUsage(ChatResponseMetadata metadata) {
        return metadata != null ? metadata.getUsage() : null;
    }

    private int safeInt(Integer value) {
        return value != null ? value : 0;
    }
}