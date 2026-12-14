package com.casrusil.siierpai.shared.infrastructure.web;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;

/** F35: los mensajes en inglés no llegan a la pantalla; los en español pasan tal cual. */
class SpanishErrorMessagesTest {

    @Test
    void detectaMensajesEnIngles() {
        assertThat(SpanishErrorMessages.looksEnglish("SII Token not found. Authenticate first.")).isTrue();
        assertThat(SpanishErrorMessages.looksEnglish("Invitation has expired")).isTrue();
        assertThat(SpanishErrorMessages.looksEnglish("Company not found")).isTrue();
        assertThat(SpanishErrorMessages.looksEnglish("Can only start scheduled maintenance")).isTrue();
    }

    @Test
    void respetaMensajesEnEspanol() {
        assertThat(SpanishErrorMessages.looksEnglish("La factura no existe en tu empresa.")).isFalse();
        assertThat(SpanishErrorMessages.looksEnglish("Audita el período antes de cerrarlo")).isFalse();
        assertThat(SpanishErrorMessages.looksEnglish("Rango de fechas inválido")).isFalse();
        assertThat(SpanishErrorMessages.looksEnglish("Ese email ya es usuario activo de esta empresa")).isFalse();
    }

    @Test
    void cambiaElInglesPorUnMensajeGenerico() {
        assertThat(SpanishErrorMessages.orGeneric("Invitation has expired", HttpStatus.CONFLICT))
                .isEqualTo("La operación no se puede realizar en el estado actual del registro.");
        assertThat(SpanishErrorMessages.orGeneric("Monto inválido", HttpStatus.BAD_REQUEST))
                .isEqualTo("Monto inválido");
        assertThat(SpanishErrorMessages.orGeneric(null, HttpStatus.NOT_FOUND))
                .isEqualTo("No se encontró el recurso solicitado.");
    }
}
