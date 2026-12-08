package com.casrusil.siierpai.modules.ai_assistant.domain.model;

/** Argumentos de herramienta fuera del esquema declarado. El mensaje es seguro para el modelo. */
public class ToolArgumentException extends RuntimeException {
    public ToolArgumentException(String message) {
        super(message);
    }
}
