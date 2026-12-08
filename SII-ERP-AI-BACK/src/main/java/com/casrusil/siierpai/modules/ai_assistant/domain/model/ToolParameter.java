package com.casrusil.siierpai.modules.ai_assistant.domain.model;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Parámetro de una herramienta del asistente (subconjunto de JSON Schema).
 *
 * @param name        nombre del parámetro
 * @param type        tipo JSON
 * @param description descripción para el modelo
 * @param required    obligatorio
 * @param enumValues  valores permitidos (solo STRING); vacío = libre
 * @param pattern     expresión regular que debe cumplir (solo STRING); null = libre
 */
public record ToolParameter(String name, Type type, String description, boolean required,
        List<String> enumValues, String pattern) {

    public enum Type {
        STRING, INTEGER, NUMBER
    }

    /** Período contable YYYY-MM. */
    public static final String PERIOD_PATTERN = "^\\d{4}-(0[1-9]|1[0-2])$";
    /** Fecha ISO YYYY-MM-DD. */
    public static final String DATE_PATTERN = "^\\d{4}-(0[1-9]|1[0-2])-(0[1-9]|[12]\\d|3[01])$";

    public ToolParameter {
        enumValues = enumValues == null ? List.of() : List.copyOf(enumValues);
        if (pattern != null) {
            Pattern.compile(pattern);
        }
    }

    public static ToolParameter period(String description, boolean required) {
        return new ToolParameter("period", Type.STRING, description + " Formato YYYY-MM.", required, List.of(),
                PERIOD_PATTERN);
    }

    public static ToolParameter string(String name, String description, boolean required) {
        return new ToolParameter(name, Type.STRING, description, required, List.of(), null);
    }

    public static ToolParameter date(String name, String description, boolean required) {
        return new ToolParameter(name, Type.STRING, description + " Formato YYYY-MM-DD.", required, List.of(),
                DATE_PATTERN);
    }

    public static ToolParameter enumeration(String name, String description, boolean required, String... values) {
        return new ToolParameter(name, Type.STRING, description, required, List.of(values), null);
    }

    public static ToolParameter integer(String name, String description, boolean required) {
        return new ToolParameter(name, Type.INTEGER, description, required, List.of(), null);
    }

    public static ToolParameter number(String name, String description, boolean required) {
        return new ToolParameter(name, Type.NUMBER, description, required, List.of(), null);
    }
}
