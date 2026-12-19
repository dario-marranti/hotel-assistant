package com.dariomarranti.hotelassistant.application.agent;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

@Component
public class SystemPromptProvider {

    private final String basePrompt;

    public SystemPromptProvider(
            @Value("classpath:prompts/hotel-assistant-system.txt") Resource promptResource
    ) {
        this.basePrompt = loadPrompt(promptResource);
    }

    public String buildForSession(String activeHotelId) {
        if (activeHotelId == null || activeHotelId.isBlank()) {
            return basePrompt;
        }
        return basePrompt + "\n\n## Contexto activo de sesión\n- hotelId seleccionado: " + activeHotelId.trim();
    }

    private String loadPrompt(Resource resource) {
        try (var inputStream = resource.getInputStream()) {
            String content = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8).trim();
            if (content.isEmpty()) {
                throw new IllegalStateException("System prompt resource is empty: " + resource.getDescription());
            }
            return content;
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to load system prompt resource", ex);
        }
    }
}