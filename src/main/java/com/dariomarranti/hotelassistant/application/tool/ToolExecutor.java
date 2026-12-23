package com.dariomarranti.hotelassistant.application.tool;

import com.dariomarranti.hotelassistant.application.HotelSearchRejectedException;
import com.dariomarranti.hotelassistant.application.HotelSearchUnavailableException;
import com.dariomarranti.hotelassistant.application.port.out.HotelCatalogSearchPort;
import com.dariomarranti.hotelassistant.application.port.out.HotelSearchGateway;
import com.dariomarranti.hotelassistant.domain.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Ejecuta las herramientas solicitadas por el modelo.
 * El modelo propone argumentos; este componente los valida
 * antes de invocar los servicios externos y devuelve resultados tipados.
 *
 * Herramientas: register_search y get_search_count (hotel-search) y search_hotel_catalog (RAG sobre
 * políticas, servicios y FAQs).
 */
@Component
public class ToolExecutor {

    public static final String REGISTER_SEARCH = "register_search";
    public static final String GET_SEARCH_COUNT = "get_search_count";
    public static final String TOOL_SEARCH_HOTEL_CATALOG = "search_hotel_catalog";

    static final int MAX_GUESTS = 20;
    static final int MAX_AGE = 120;
    static final int MAX_QUERY_LENGTH = 300;
    static final int MAX_TOP_K = 10;
    static final int MAX_CATALOG_HOTEL_ID_LENGTH = 50;

    private static final Logger log = LoggerFactory.getLogger(ToolExecutor.class);
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT);
    private static final Pattern HOTEL_ID = Pattern.compile("^[a-zA-Z0-9]+$");
    private static final Pattern AGE_TOKEN = Pattern.compile("^\\d{1,3}$");
    private static final String AGES_HINT =
            "ages debe ser una lista JSON de números enteros, por ejemplo [30, 29, 1, 3]";

    private final HotelSearchGateway gateway;
    private final HotelCatalogSearchPort catalog;
    private final ObjectMapper mapper;
    private final int defaultTopK;
    private final double defaultMinScore;

    public ToolExecutor(HotelSearchGateway gateway,
                        HotelCatalogSearchPort catalog,
                        ObjectMapper mapper,
                        @Value("${assistant.rag.top-k:4}") int defaultTopK,
                        @Value("${assistant.rag.min-score:0.65}") double defaultMinScore) {
        this.gateway = gateway;
        this.catalog = catalog;
        this.mapper = mapper;
        this.defaultTopK = defaultTopK > 0 ? Math.min(defaultTopK, MAX_TOP_K) : 4;
        this.defaultMinScore = (defaultMinScore > 0 && defaultMinScore <= 1) ? defaultMinScore : 0.65d;
    }

    public List<ToolSpec> specs() {
        return List.of(
                new ToolSpec(REGISTER_SEARCH,
                        "Registra una búsqueda de disponibilidad de hotel y devuelve su searchId. "
                                + "Usala SOLO si la persona pidió registrarla y dio todos los datos.",
                        Map.of("type", "object",
                                "properties", Map.of(
                                        "hotelId", Map.of("type", "string",
                                                "description", "Identificador alfanumérico del hotel"),
                                        "checkIn", Map.of("type", "string",
                                                "description", "Fecha de ingreso en formato dd/MM/yyyy"),
                                        "checkOut", Map.of("type", "string",
                                                "description", "Fecha de egreso en formato dd/MM/yyyy, posterior al ingreso"),
                                        "ages", Map.of("type", "array",
                                                "items", Map.of("type", "integer"),
                                                "description", "Edad de cada huésped en años, lista de números enteros. Ejemplo: [30, 29, 1, 3]")),
                                "required", List.of("hotelId", "checkIn", "checkOut", "ages"))),
                new ToolSpec(GET_SEARCH_COUNT,
                        "Informa cuántas veces se hizo una búsqueda idéntica, a partir de su searchId.",
                        Map.of("type", "object",
                                "properties", Map.of(
                                        "searchId", Map.of("type", "string",
                                                "description", "UUID devuelto al registrar la búsqueda")),
                                "required", List.of("searchId"))),
                new ToolSpec(TOOL_SEARCH_HOTEL_CATALOG,
                        "Busca políticas, servicios, horarios y preguntas frecuentes del catálogo de hoteles "
                                + "(check-in, check-out, cancelaciones, mascotas, estacionamiento, desayuno, spa).",
                        Map.of("type", "object",
                                "properties", Map.of(
                                        "query", Map.of("type", "string",
                                                "description", "Consulta sobre una política, servicio o pregunta frecuente"),
                                        "hotelId", Map.of("type", "string",
                                                "description", "Identificador del hotel, si la persona lo indicó"),
                                        "topK", Map.of("type", "integer",
                                                "description", "Cantidad máxima de fragmentos (opcional, hasta " + MAX_TOP_K + ")")),
                                "required", List.of("query"))));
    }

    public ToolExecutionResult execute(ToolCall call) {
        Objects.requireNonNull(call, "call no puede ser null");

        String toolName = call.name() == null || call.name().isBlank()
                ? "unknown_tool"
                : call.name();

        try {
            JsonNode args = parseArguments(call.argumentsJson());

            return switch (toolName) {
                case REGISTER_SEARCH -> registerSearch(args);
                case GET_SEARCH_COUNT -> getSearchCount(args);
                case TOOL_SEARCH_HOTEL_CATALOG -> searchHotelCatalog(args);
                default -> new ToolExecutionFailure(
                        toolName,
                        ToolFailureType.UNKNOWN_TOOL,
                        "Herramienta desconocida: " + toolName
                );
            };

        } catch (InvalidArgumentsException e) {
            return new ToolExecutionFailure(
                    toolName,
                    ToolFailureType.INVALID_ARGUMENTS,
                    e.getMessage()
            );

        } catch (HotelSearchRejectedException e) {
            return new ToolExecutionFailure(
                    toolName,
                    ToolFailureType.REJECTED,
                    e.getMessage()
            );

        } catch (HotelSearchUnavailableException e) {
            log.warn("hotel_search_unavailable tool={} reason={}", toolName, e.getMessage());

            return new ToolExecutionFailure(
                    toolName,
                    ToolFailureType.UNAVAILABLE,
                    "El servicio de búsquedas no está disponible en este momento."
            );
        }
    }
    // ---------------- herramientas ----------------
    private RegisterSearchResult registerSearch(JsonNode args) {
        String hotelId = requiredText(args, "hotelId");

        if (!HOTEL_ID.matcher(hotelId).matches()) {
            throw new InvalidArgumentsException("hotelId debe ser alfanumérico");
        }

        LocalDate checkIn = requiredDate(args, "checkIn");
        LocalDate checkOut = requiredDate(args, "checkOut");

        if (!checkIn.isBefore(checkOut)) {
            throw new InvalidArgumentsException("checkIn debe ser anterior a checkOut");
        }

        List<Integer> ages = requiredAges(args);

            String searchId = gateway.registerSearch(
                new SearchParams(hotelId, checkIn, checkOut, ages)
        );

        return new RegisterSearchResult(searchId);
    }

    private ToolExecutionResult getSearchCount(JsonNode args) {
        String searchId = requiredText(args, "searchId");

        try {
            UUID.fromString(searchId);
        } catch (IllegalArgumentException e) {
            throw new InvalidArgumentsException("searchId debe ser un UUID válido");
        }

        SearchCountLookupResult result = gateway.getCount(searchId);

        if (result == null) {
            throw new IllegalStateException(
                    "HotelSearchGateway devolvió un resultado null"
            );
        }

        if (result instanceof SearchCountFound found) {
            return new SearchCountFoundResult(found.search());
        }

        if (result instanceof SearchCountPending pending) {
            return new SearchCountPendingResult(pending.searchId());
        }

        throw new IllegalStateException(
                "Tipo de resultado no soportado: " + result.getClass().getName()
        );
    }

    private ToolExecutionResult searchHotelCatalog(JsonNode args) {
        String query = requiredText(args, "query");
        if (query.length() > MAX_QUERY_LENGTH) {
            throw new InvalidArgumentsException("query admite como máximo " + MAX_QUERY_LENGTH + " caracteres");
        }
        String hotelId = optionalText(args, "hotelId");
        if (hotelId != null && hotelId.length() > MAX_CATALOG_HOTEL_ID_LENGTH) {
            throw new InvalidArgumentsException("hotelId es demasiado largo");
        }
        // topK es opcional y está acotado: el modelo no puede pedir más de MAX_TOP_K fragmentos.
        // El umbral de similitud NO lo decide el modelo: lo fija la configuración.
        int topK = defaultTopK;
        JsonNode topKNode = args.get("topK");
        if (topKNode != null && topKNode.isIntegralNumber() && topKNode.asInt() > 0) {
            topK = Math.min(topKNode.asInt(), MAX_TOP_K);
        }

        try {
            List<RetrievedChunk> chunks = catalog.search(query, hotelId, topK, defaultMinScore);
            return new CatalogSearchResult(query, hotelId, chunks);
        } catch (RuntimeException e) {
            log.warn("catalog_unavailable tool={} cause={}", TOOL_SEARCH_HOTEL_CATALOG, e.getClass().getSimpleName());
            return new ToolExecutionFailure(
                    TOOL_SEARCH_HOTEL_CATALOG,
                    ToolFailureType.UNAVAILABLE,
                    "El catálogo de hoteles no está disponible en este momento.");
        }
    }

    // ---------------- validación ----------------

    private JsonNode parseArguments(String argumentsJson) {
        if (argumentsJson == null || argumentsJson.isBlank()) {
            return mapper.createObjectNode();
        }
        try {
            JsonNode node = mapper.readTree(argumentsJson);
            if (node == null || !node.isObject()) {
                throw new InvalidArgumentsException("Los argumentos deben ser un objeto JSON");
            }
            return node;
        } catch (JsonProcessingException e) {
            throw new InvalidArgumentsException("Los argumentos no son un JSON válido");
        }
    }

    private static String requiredText(JsonNode args, String field) {
        JsonNode node = args.get(field);
        if (node == null || !node.isTextual() || node.asText().isBlank()) {
            throw new InvalidArgumentsException(field + " es obligatorio y debe ser texto");
        }
        return node.asText().trim();
    }

    private static String optionalText(JsonNode args, String field) {
        JsonNode node = args.get(field);
        if (node == null || !node.isTextual() || node.asText().isBlank()) {
            return null;
        }
        return node.asText().trim();
    }

    private static LocalDate requiredDate(JsonNode args, String field) {
        String text = requiredText(args, field);
        try {
            return LocalDate.parse(text, DATE);
        } catch (DateTimeParseException e) {
            throw new InvalidArgumentsException(field + " debe tener formato dd/MM/yyyy y ser una fecha válida");
        }
    }

    /**
     * Acepta una lista de enteros y también formatos inequívocos que los modelos chicos suelen producir
     * (["30","29"], "[30, 29]" o "30,29"). Siempre se valida el rango; nunca se infieren datos.
     */
    private static List<Integer> requiredAges(JsonNode args) {
        JsonNode node = args.get("ages");
        if (node == null || node.isNull()) {
            throw new InvalidArgumentsException("ages es obligatorio: " + AGES_HINT);
        }

        List<Integer> ages = new ArrayList<>();
        if (node.isArray()) {
            for (JsonNode item : node) {
                ages.add(parseAge(item));
            }
        } else if (node.isTextual()) {
            String cleaned = node.asText().replace("[", "").replace("]", "").trim();
            if (!cleaned.isEmpty()) {
                for (String token : cleaned.split("[,;\\s]+")) {
                    ages.add(parseAge(token));
                }
            }
        } else {
            throw new InvalidArgumentsException(AGES_HINT);
        }

        if (ages.isEmpty()) {
            throw new InvalidArgumentsException("ages debe tener al menos una edad: " + AGES_HINT);
        }
        if (ages.size() > MAX_GUESTS) {
            throw new InvalidArgumentsException("ages admite como máximo " + MAX_GUESTS + " huéspedes");
        }
        return ages;
    }

    private static int parseAge(JsonNode item) {
        if (item.isIntegralNumber()) {
            return checkAgeRange(item.asInt());
        }
        if (item.isTextual()) {
            return parseAge(item.asText());
        }
        throw new InvalidArgumentsException("Cada edad debe ser un número entero. " + AGES_HINT);
    }

    private static int parseAge(String token) {
        String trimmed = token.trim();
        if (!AGE_TOKEN.matcher(trimmed).matches()) {
            throw new InvalidArgumentsException("Cada edad debe ser un número entero. " + AGES_HINT);
        }
        return checkAgeRange(Integer.parseInt(trimmed));
    }

    private static int checkAgeRange(int age) {
        if (age < 0 || age > MAX_AGE) {
            throw new InvalidArgumentsException("Cada edad debe estar entre 0 y " + MAX_AGE);
        }
        return age;
    }

    // ---------------- salida ----------------

    private static final class InvalidArgumentsException extends RuntimeException {
        InvalidArgumentsException(String message) {
            super(message);
        }
    }
}
