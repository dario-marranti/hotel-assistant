package com.dariomarranti.hotelassistant.adapter.out.llm.springai;

import com.dariomarranti.hotelassistant.domain.ChatMessage;
import com.dariomarranti.hotelassistant.domain.ToolCall;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class SpringAiMessageMapper {

    public List<Message> toSpringMessages(
            String systemPrompt,
            List<ChatMessage> messages) {

        Objects.requireNonNull(systemPrompt, "systemPrompt no puede ser null");
        Objects.requireNonNull(messages, "messages no puede ser null");

        List<Message> result = new ArrayList<>();
        Map<String, String> toolNamesByCallId = new HashMap<>();

        result.add(new SystemMessage(systemPrompt));

        for (ChatMessage message : messages) {
            Objects.requireNonNull(message, "message no puede ser null");

            switch (message.role()) {
                case USER -> result.add(new UserMessage(message.content()));

                case ASSISTANT -> {
                    List<ToolCall> domainToolCalls =
                            message.toolCalls() == null ? List.of() : message.toolCalls();

                    List<AssistantMessage.ToolCall> toolCalls = domainToolCalls.stream()
                            .map(this::toSpringToolCall)
                            .toList();

                    for (ToolCall toolCall : domainToolCalls) {
                        String previousName = toolNamesByCallId.putIfAbsent(
                                toolCall.id(),
                                toolCall.name()
                        );

                        if (previousName != null
                                && !previousName.equals(toolCall.name())) {
                            throw new IllegalArgumentException(
                                    "Identificador de tool call duplicado: "
                                            + toolCall.id()
                            );
                        }
                    }

                    result.add(new AssistantMessage(
                            message.content(),
                            Collections.emptyMap(),
                            toolCalls
                    ));
                }

                case TOOL -> {
                    String toolCallId = Objects.requireNonNull(
                            message.toolCallId(),
                            "toolCallId no puede ser null"
                    );

                    String toolName = toolNamesByCallId.get(toolCallId);

                    if (toolName == null) {
                        throw new IllegalArgumentException(
                                "No se encontró una llamada ASSISTANT "
                                        + "para toolCallId: " + toolCallId
                        );
                    }

                    ToolResponseMessage.ToolResponse response =
                            new ToolResponseMessage.ToolResponse(
                                    toolCallId,
                                    toolName,
                                    message.content()
                            );

                    result.add(new ToolResponseMessage(List.of(response)));
                }
            }
        }

        return List.copyOf(result);
    }

    private AssistantMessage.ToolCall toSpringToolCall(ToolCall toolCall) {
        return new AssistantMessage.ToolCall(
                toolCall.id(),
                "function",
                toolCall.name(),
                toolCall.argumentsJson()
        );
    }
}