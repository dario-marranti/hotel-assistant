package com.dariomarranti.hotelassistant.domain;

/** Pedido del modelo de ejecutar una herramienta. Los argumentos llegan como JSON sin validar. */
public record ToolCall(String id, String name, String argumentsJson) {
}
