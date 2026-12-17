package com.dariomarranti.hotelassistant.domain;

import java.util.Map;

/** Descripción de una herramienta que se le ofrece al modelo. {@code parameters} es un JSON Schema. */
public record ToolSpec(String name, String description, Map<String, Object> parameters) {
}
