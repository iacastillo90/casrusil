package com.casrusil.siierpai.modules.ai_assistant.domain.model;

import java.util.List;
import java.util.Set;

/**
 * Herramienta que el asistente de IA puede invocar.
 *
 * <p>Reglas (P5):
 * <ul>
 * <li>Cada herramienta declara su esquema de parámetros ({@link #parameters()}); el
 * ejecutor rechaza argumentos fuera del esquema antes de llamarla. Ninguna
 * herramienta recibe la empresa por parámetro: la empresa sale siempre de
 * {@code CompanyContext} (la sesión), nunca del modelo.</li>
 * <li>{@link #allowedRoles()} replica el {@code @PreAuthorize} del endpoint que expone
 * el mismo dato: el asistente no puede ser una puerta trasera a datos que el rol no
 * ve por la API.</li>
 * <li>Si {@link #writes()} es true, el ejecutor nunca la corre directamente: crea una
 * acción pendiente que un humano aprueba explícitamente.</li>
 * </ul>
 */
public interface Tool {

    String name();

    String description();

    /** Esquema de parámetros. Vacío = sin parámetros. */
    default List<ToolParameter> parameters() {
        return List.of();
    }

    /** Roles (sin prefijo ROLE_) que pueden usar la herramienta. */
    Set<String> allowedRoles();

    /** true si la herramienta escribe datos: requiere aprobación humana. */
    default boolean writes() {
        return false;
    }

    /**
     * Resumen legible de lo que hará una herramienta de escritura con estos argumentos,
     * para mostrarlo al humano antes de aprobar.
     */
    default String describeAction(ToolArguments arguments) {
        return name() + " " + arguments.raw();
    }

    /**
     * Ejecuta la herramienta con argumentos ya validados contra {@link #parameters()}.
     * Debe devolver datos (idealmente JSON) y nunca mensajes de excepción crudos.
     */
    String execute(ToolArguments arguments);
}
