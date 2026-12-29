package com.dariomarranti.hotelassistant.eval;

import com.dariomarranti.hotelassistant.application.port.out.LlmClient;
import com.dariomarranti.hotelassistant.application.port.out.LlmReply;
import com.dariomarranti.hotelassistant.domain.ChatMessage;
import com.dariomarranti.hotelassistant.domain.ToolSpec;
import java.util.ArrayList;
import java.util.List;

/** Decorador: deja pasar la llamada al modelo y registra qué respondió y cuánto tardó. */
final class RecordingLlmClient implements LlmClient {

    record Exchange(int toolsOffered, LlmReply reply, long millis) {
    }

    private final LlmClient delegate;
    private final List<Exchange> exchanges = new ArrayList<>();

    RecordingLlmClient(LlmClient delegate) {
        this.delegate = delegate;
    }

    @Override
    public LlmReply complete(String systemPrompt, List<ChatMessage> messages, List<ToolSpec> tools) {
        long start = System.nanoTime();
        LlmReply reply = delegate.complete(systemPrompt, messages, tools);
        exchanges.add(new Exchange(tools.size(), reply, (System.nanoTime() - start) / 1_000_000));
        return reply;
    }

    List<Exchange> exchanges() {
        return exchanges;
    }
}
