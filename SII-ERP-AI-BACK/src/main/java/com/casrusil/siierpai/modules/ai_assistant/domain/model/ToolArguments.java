package com.casrusil.siierpai.modules.ai_assistant.domain.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Argumentos de una herramienta, validados contra su esquema.
 *
 * <p>Se rechaza: JSON inválido, parámetros desconocidos (por ejemplo un
 * {@code companyId} inyectado por el modelo), tipos incorrectos, valores fuera del
 * enum o del patrón, y obligatorios ausentes.
 */
public final class ToolArguments {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Map<String, Object> values;
    private final String raw;

    private ToolArguments(Map<String, Object> values, String raw) {
        this.values = Collections.unmodifiableMap(values);
        this.raw = raw;
    }

    public static ToolArguments empty() {
        return new ToolArguments(new LinkedHashMap<>(), "{}");
    }

    public static ToolArguments parse(String json, List<ToolParameter> schema) {
        String source = (json == null || json.isBlank()) ? "{}" : json.trim();
        JsonNode node;
        try {
            node = MAPPER.readTree(source);
        } catch (Exception e) {
            throw new ToolArgumentException("Los argumentos deben ser un objeto JSON.");
        }
        if (node == null || node.isNull()) {
            node = MAPPER.createObjectNode();
        }
        if (!node.isObject()) {
            throw new ToolArgumentException("Los argumentos deben ser un objeto JSON.");
        }
        Map<String, ToolParameter> byName = new LinkedHashMap<>();
        for (ToolParameter p : schema) {
            byName.put(p.name(), p);
        }
        Map<String, Object> values = new LinkedHashMap<>();
        Iterator<Map.Entry<String, JsonNode>> fields = ((ObjectNode) node).fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            ToolParameter p = byName.get(field.getKey());
            if (p == null) {
                throw new ToolArgumentException("Parámetro no permitido: " + field.getKey());
            }
            JsonNode v = field.getValue();
            if (v == null || v.isNull()) {
                continue;
            }
            values.put(p.name(), convert(p, v));
        }
        for (ToolParameter p : schema) {
            if (p.required() && !values.containsKey(p.name())) {
                throw new ToolArgumentException("Falta el parámetro obligatorio: " + p.name());
            }
        }
        return new ToolArguments(values, source);
    }

    private static Object convert(ToolParameter p, JsonNode v) {
        switch (p.type()) {
            case STRING -> {
                if (!v.isTextual()) {
                    throw new ToolArgumentException("El parámetro " + p.name() + " debe ser texto.");
                }
                String s = v.asText().trim();
                if (s.length() > 200) {
                    throw new ToolArgumentException("El parámetro " + p.name() + " es demasiado largo.");
                }
                if (!p.enumValues().isEmpty() && !p.enumValues().contains(s)) {
                    throw new ToolArgumentException(
                            "El parámetro " + p.name() + " debe ser uno de " + p.enumValues() + ".");
                }
                if (p.pattern() != null && !Pattern.matches(p.pattern(), s)) {
                    throw new ToolArgumentException("El parámetro " + p.name() + " no tiene el formato esperado.");
                }
                return s;
            }
            case INTEGER -> {
                if (!v.isIntegralNumber() && !(v.isTextual() && v.asText().trim().matches("-?\\d{1,18}"))) {
                    throw new ToolArgumentException("El parámetro " + p.name() + " debe ser un entero.");
                }
                return v.isTextual() ? Long.parseLong(v.asText().trim()) : v.asLong();
            }
            case NUMBER -> {
                if (!v.isNumber() && !(v.isTextual() && v.asText().trim().matches("-?\\d{1,15}(\\.\\d+)?"))) {
                    throw new ToolArgumentException("El parámetro " + p.name() + " debe ser un número.");
                }
                return v.isTextual() ? new BigDecimal(v.asText().trim()) : v.decimalValue();
            }
            default -> throw new ToolArgumentException("Tipo no soportado.");
        }
    }

    public String raw() {
        return raw;
    }

    public Map<String, Object> asMap() {
        return values;
    }

    public boolean has(String name) {
        return values.containsKey(name);
    }

    public Optional<String> string(String name) {
        return Optional.ofNullable((String) values.get(name));
    }

    public Optional<Long> integer(String name) {
        return Optional.ofNullable((Long) values.get(name));
    }

    public Optional<BigDecimal> number(String name) {
        return Optional.ofNullable((BigDecimal) values.get(name));
    }

    public Optional<YearMonth> period(String name) {
        return string(name).map(YearMonth::parse);
    }

    public Optional<LocalDate> date(String name) {
        return string(name).map(LocalDate::parse);
    }
}
