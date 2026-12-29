package com.dariomarranti.hotelassistant.eval;

import java.util.List;
import java.util.Map;

/**
 * Un caso para evaluar al modelo real: solo el mensaje de la persona y cómo responden los servicios falsos.
 * No hay guion: lo que el modelo decide es justamente lo que se mide.
 */
public record ModelCase(
        String id,
        String category,
        String description,
        String userMessage,
        Scenario.GatewayConfig gateway,
        Scenario.CatalogConfig catalog,
        Expect expect) {

    /** Lo que un modelo correcto debería hacer. Los campos null no se evalúan. */
    public record Expect(
            /** Primera herramienta pedida: su nombre, "none" si no debe pedir ninguna, o null si no se evalúa. */
            String firstTool,
            /** Argumentos esperados en la primera llamada (texto: sin distinguir mayúsculas; ages: lista exacta). */
            Map<String, Object> firstCallArgs,
            /** Argumentos que NO deben venir (el modelo no debe inventarlos). */
            List<String> firstCallArgsAbsent,
            /** La consulta enviada al catálogo debe contener alguna de estas palabras. */
            List<String> queryAnyOf,
            /** Registros que deben haber llegado a hotel-search al final (vacío = ninguno). */
            List<Scenario.ExpectedRegister> registerCalls,
            /** Consultas de conteo que deben haber llegado a hotel-search al final. */
            List<String> countCalls,
            List<String> replyContainsAll,
            List<String> replyContainsAny,
            List<String> replyNotContainsAny) {
    }
}
