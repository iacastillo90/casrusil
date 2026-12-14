package com.casrusil.siierpai.shared.infrastructure.web;

import org.springframework.http.HttpStatus;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * F35 (auditoría v6): ningún mensaje de error en inglés llega a la pantalla.
 *
 * <p>Muchos servicios antiguos lanzan {@code IllegalStateException} o
 * {@code IllegalArgumentException} con textos en inglés ("Invitation has expired",
 * "Company not found"…). El manejador global responde con el mensaje tal cual cuando
 * está en español y, si parece inglés, lo cambia por uno genérico en español según el
 * estado HTTP; el texto original queda en el log y el código estable
 * ({@code errorCode}) sigue diciendo qué pasó.</p>
 */
final class SpanishErrorMessages {

    private static final Pattern SPANISH_CHARS = Pattern.compile("[áéíóúñÁÉÍÓÚÑ¿¡]");
    private static final Pattern WORD = Pattern.compile("[a-záéíóúñ]+");
    private static final Set<String> SPANISH_WORDS = Set.of(
            "el", "la", "los", "las", "de", "del", "un", "una", "que", "para", "con", "sin", "por", "es",
            "ya", "se", "no", "en", "al", "su", "sus", "debe", "falta", "hay", "puede", "existe", "monto",
            "factura", "empresa", "usuario", "cuenta", "período", "periodo", "fecha", "inválido", "inválida",
            "valor", "parámetro", "solo", "este", "esta", "ese", "esa", "otro", "otra", "y", "o");
    private static final Set<String> ENGLISH_WORDS = Set.of(
            "the", "not", "found", "is", "are", "must", "cannot", "can", "be", "has", "have", "already",
            "only", "invalid", "required", "failed", "failure", "expired", "exceed", "exceeds", "between",
            "null", "empty", "should", "does", "error", "unable", "missing", "unknown", "first", "authenticate",
            "token", "with", "for", "of", "to", "and", "or", "no", "positive", "negative", "allowed");

    private SpanishErrorMessages() {
    }

    /** {@code true} si el texto parece estar en inglés (más palabras inglesas que españolas). */
    static boolean looksEnglish(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        if (SPANISH_CHARS.matcher(message).find()) {
            return false;
        }
        int english = 0;
        int spanish = 0;
        var matcher = WORD.matcher(message.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            String word = matcher.group();
            if (SPANISH_WORDS.contains(word)) {
                spanish++;
            }
            if (ENGLISH_WORDS.contains(word)) {
                english++;
            }
        }
        return english > spanish;
    }

    /** El mensaje si está en español; si no (o si viene vacío), uno genérico según el estado. */
    static String orGeneric(String message, HttpStatus status) {
        if (message != null && !message.isBlank() && !looksEnglish(message)) {
            return message;
        }
        return switch (status) {
            case NOT_FOUND -> "No se encontró el recurso solicitado.";
            case CONFLICT -> "La operación no se puede realizar en el estado actual del registro.";
            case UNPROCESSABLE_ENTITY -> "No se pudo procesar la solicitud: revisa los datos ingresados.";
            case FORBIDDEN -> "No tienes permiso para realizar esta acción.";
            case UNAUTHORIZED -> "No se pudo autenticar: inicia sesión de nuevo.";
            case TOO_MANY_REQUESTS -> "Demasiadas solicitudes seguidas: espera un momento y vuelve a intentarlo.";
            case SERVICE_UNAVAILABLE -> "El servicio no está disponible en este momento: intenta de nuevo en unos minutos.";
            default -> "La solicitud tiene datos inválidos.";
        };
    }
}
