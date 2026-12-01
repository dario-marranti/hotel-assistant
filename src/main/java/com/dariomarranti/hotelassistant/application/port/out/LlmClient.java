package com.dariomarranti.hotelassistant.application.port.out;

import com.dariomarranti.hotelassistant.domain.ChatMessage;

import java.util.List;

/**
 * Puerto de salida hacia el proveedor de LLM. El dominio no conoce HTTP ni proveedores:
 * cambiar de proveedor es escribir otro adaptador.
 */
public interface LlmClient {

    LlmReply complete(String systemPrompt, List<ChatMessage> messages);
}
