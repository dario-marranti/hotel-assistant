package com.dariomarranti.hotelassistant.adapter.in.web;

import com.dariomarranti.hotelassistant.application.ChatService;
import com.dariomarranti.hotelassistant.application.port.out.LlmReply;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping
    public ChatResponse chat(@Valid @RequestBody ChatRequest request) {
        LlmReply reply = chatService.chat(request.message());
        return new ChatResponse(reply.text(), reply.inputTokens(), reply.outputTokens());
    }
}
