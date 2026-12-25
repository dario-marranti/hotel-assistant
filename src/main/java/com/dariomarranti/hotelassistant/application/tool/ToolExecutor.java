package com.dariomarranti.hotelassistant.application.tool;

import com.dariomarranti.hotelassistant.application.HotelSearchRejectedException;
import com.dariomarranti.hotelassistant.application.HotelSearchUnavailableException;
import com.dariomarranti.hotelassistant.application.port.out.HotelCatalogSearchPort;
import com.dariomarranti.hotelassistant.application.port.out.HotelSearchGateway;
import com.dariomarranti.hotelassistant.domain.InvalidSearchParamsException;
import com.dariomarranti.hotelassistant.domain.RetrievedChunk;
import com.dariomarranti.hotelassistant.domain.SearchCountLookupResult;
import com.dariomarranti.hotelassistant.domain.SearchParams;
import com.dariomarranti.hotelassistant.domain.ToolCall;
import com.dariomarranti.hotelassistant.domain.ToolSpec;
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
 */
@Component
public class ToolExecutor {

    public static final String REGISTER_SEARCH = "register_search";
    public static final String GET_SEARCH_COUNT = "get_search_count";
    public static final String SEARCH_HOTEL_CATALOG = "search_hotel_catalog";

    static final int MAX_GUESTS = SearchParams.MAX_GUESTS;
    static final int MAX_AGE = SearchParams.MAX_AGE;

    private static final Logger log = LoggerFactory.getLogger(ToolExecutor.class);
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT);
    private static final Pattern AGE_TOKEN = Pattern.compile("^\\d{1,3}$");
    private static final String AGES_HINT =
            "ages debe ser una lista JSON de números enteros, por ejemplo [30, 29, 1, 3]";

    private final HotelSearchGateway gateway;
    private final HotelCatalogSearchPort catalog;
    private final ObjectMapper mapper;
    private final int catalogTopK;
    private final double catalogMinScore;

    public ToolExecutor(
            HotelSearchGateway gateway,
            HotelCatalogSearchPort catalog,
            ObjectMapper mapper,
            @Value("${assistant.rag.top-k:4}") int catalogTopK,
            @Value("${assistant.rag.min-score:0.55}") double catalogMinScore) {
        this.gateway = gateway;
        this.catalog = catalog;
        this.mapper = mapper;
        this.catalogTopK = catalogTopK;
        this.catalogMinScore = catalogMinScore;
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
                new ToolSpec(SEARCH_HOTEL_CATALOG,
                        "Busca en el catálogo políticas, servicios, horarios y preguntas frecuentes de los hoteles "
                                + "(check-in, check-out, cancelaciones, mascotas, desayuno, spa, estacionamiento). "
                                + "No sirve para disponibilidad ni precios.",
                        Map.of("type", "object",
                                "properties", Map.of(
                                        "query", Map.of("type", "string",
                                                "description", "Consulta en lenguaje natural, por ejemplo: horario de desayuno"),
                                        "hotelId", Map.of("type", "string",
                                                "description", "Identificador alfanumérico del hotel, solo si la persona lo indicó")),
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
                case SEARCH_HOTEL_CATALOG -> searchHotelCatalog(args);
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
        LocalDate checkIn = requiredDate(args, "checkIn");
        LocalDate checkOut = requiredDate(args, "checkOut");
        List<Integer> ages = requiredAges(args);

        // Las reglas de negocio (hotelId, orden de fechas, huéspedes) viven en SearchParams.
        SearchParams params;
        try {
            params = new SearchParams(hotelId, checkIn, checkOut, ages);
        } catch (InvalidSearchParamsException e) {
            throw new InvalidArgumentsException(e.getMessage());
        }

        return new RegisterSearchResult(gateway.registerSearch(params));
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
            throw new IllegalStateException("HotelSearchGateway devolvió un resultado null");
        }

        return CountLookupMapper.toToolResult(result);
    }

    private ToolExecutionResult searchHotelCatalog(JsonNode args) {
        String query = requiredText(args, "query");
        String hotelId = optionalText(args, "hotelId");

        if (hotelId != null && !SearchParams.isValidHotelId(hotelId)) {
            throw new InvalidArgumentsException("hotelId debe ser alfanumérico");
        }

        try {
            List<RetrievedChunk> chunks = catalog.search(query, hotelId, catalogTopK, catalogMinScore);
            return new CatalogSearchResult(query, hotelId, chunks);

        } catch (RuntimeException e) {
            // El detalle técnico (conexión, SQL, embeddings) queda en el log, no en lo que ve el modelo.
            log.warn("catalog_search_failed reason={}", e.getMessage(), e);
            return new ToolExecutionFailure(
                    SEARCH_HOTEL_CATALOG,
                    ToolFailureType.UNAVAILABLE,
                    "El catálogo no está disponible en este momento.");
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
        if (node == null || node.isNull() || (node.isTextual() && node.asText().isBlank())) {
            return null;
        }
        if (!node.isTextual()) {
            throw new InvalidArgumentsException(field + " debe ser texto");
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
