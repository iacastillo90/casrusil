package com.casrusil.siierpai.modules.ai_assistant.application.service;

import com.casrusil.siierpai.modules.ai_assistant.domain.model.Tool;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolParameter;
import dev.langchain4j.agent.tool.ToolParameters;
import dev.langchain4j.agent.tool.ToolSpecification;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Herramientas del asistente visibles para un usuario según su rol, y su esquema
 * JSON para el proveedor de IA.
 */
public class AssistantToolRegistry {

    private final Map<String, Tool> tools = new LinkedHashMap<>();

    public AssistantToolRegistry(Collection<Tool> tools) {
        for (Tool t : tools) {
            if (this.tools.put(t.name(), t) != null) {
                throw new IllegalStateException("Herramienta duplicada: " + t.name());
            }
            for (ToolParameter p : t.parameters()) {
                String n = p.name().toLowerCase();
                if (n.contains("company") || n.contains("empresa") || n.contains("tenant")) {
                    throw new IllegalStateException(
                            "La herramienta " + t.name() + " no puede recibir la empresa por parámetro");
                }
            }
        }
    }

    /** Herramientas que puede usar alguien con estos roles (sin prefijo ROLE_). */
    public List<Tool> visibleFor(Set<String> roles) {
        return tools.values().stream().filter(t -> allowed(t, roles)).toList();
    }

    public Optional<Tool> find(String name) {
        return Optional.ofNullable(tools.get(name));
    }

    public static boolean allowed(Tool tool, Set<String> roles) {
        return roles != null && tool.allowedRoles().stream().anyMatch(roles::contains);
    }

    public List<ToolSpecification> specificationsFor(Set<String> roles) {
        return visibleFor(roles).stream().map(AssistantToolRegistry::toSpecification).toList();
    }

    static ToolSpecification toSpecification(Tool tool) {
        Map<String, Map<String, Object>> properties = new LinkedHashMap<>();
        List<String> required = new ArrayList<>();
        for (ToolParameter p : tool.parameters()) {
            Map<String, Object> prop = new LinkedHashMap<>();
            prop.put("type", switch (p.type()) {
                case STRING -> "string";
                case INTEGER -> "integer";
                case NUMBER -> "number";
            });
            prop.put("description", p.description());
            if (!p.enumValues().isEmpty()) {
                prop.put("enum", p.enumValues());
            }
            properties.put(p.name(), prop);
            if (p.required()) {
                required.add(p.name());
            }
        }
        ToolSpecification.Builder b = ToolSpecification.builder()
                .name(tool.name())
                .description(tool.description());
        if (!properties.isEmpty()) {
            b.parameters(ToolParameters.builder().properties(properties).required(required).build());
        }
        return b.build();
    }
}
