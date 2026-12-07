package com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.in.rest;

import com.casrusil.siierpai.modules.integration_sii.domain.exception.DteEmissionValidationException;
import com.casrusil.siierpai.modules.integration_sii.domain.exception.DteNotImplementedException;
import com.casrusil.siierpai.shared.infrastructure.web.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Errores propios de la integración SII, para sus controladores.
 *
 * <ul>
 * <li>{@link DteNotImplementedException} → 501 con el motivo (el manejador
 * global convertiría cualquier 5xx en un 500 genérico).</li>
 * <li>{@link DteEmissionValidationException} → 422 con los campos que faltan
 * (antes respondía 500 en el envío).</li>
 * </ul>
 */
@RestControllerAdvice(basePackages = "com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.in.rest")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SiiRestExceptionHandler {

    @ExceptionHandler(DteNotImplementedException.class)
    public ResponseEntity<ErrorResponse> handleNotImplemented(DteNotImplementedException ex,
            HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).body(new ErrorResponse(
                HttpStatus.NOT_IMPLEMENTED.value(), HttpStatus.NOT_IMPLEMENTED.getReasonPhrase(), ex.getMessage(),
                request.getRequestURI(), "NOT_IMPLEMENTED"));
    }

    @ExceptionHandler(DteEmissionValidationException.class)
    public ResponseEntity<Map<String, Object>> handleEmissionValidation(DteEmissionValidationException ex,
            HttpServletRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now());
        body.put("status", HttpStatus.UNPROCESSABLE_ENTITY.value());
        body.put("error", "DATOS_EMISION_INCOMPLETOS");
        body.put("message", ex.getMessage());
        body.put("missingFields", ex.getMissingFields());
        body.put("path", request.getRequestURI());
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(body);
    }
}
