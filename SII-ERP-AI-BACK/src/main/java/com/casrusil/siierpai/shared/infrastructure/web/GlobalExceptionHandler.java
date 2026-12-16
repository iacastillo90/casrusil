package com.casrusil.siierpai.shared.infrastructure.web;

import com.casrusil.siierpai.shared.domain.exception.DomainException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.stream.Collectors;

/**
 * Global exception handler for all REST controllers.
 * Provides consistent error responses and logging.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

        private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

        @ExceptionHandler(DomainException.class)
        public ResponseEntity<ErrorResponse> handleDomainException(
                        DomainException ex,
                        HttpServletRequest request) {
                log.warn("Domain exception: {} at {}", ex.getMessage(), request.getRequestURI());

                ErrorResponse error = new ErrorResponse(
                                HttpStatus.BAD_REQUEST.value(),
                                "Bad Request",
                                ex.getMessage(),
                                request.getRequestURI(),
                                "DOMAIN_ERROR");

                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
        }

        @ExceptionHandler(IllegalArgumentException.class)
        public ResponseEntity<ErrorResponse> handleIllegalArgumentException(
                        IllegalArgumentException ex,
                        HttpServletRequest request) {
                log.warn("Illegal argument: {} at {}", ex.getMessage(), request.getRequestURI());

                ErrorResponse error = new ErrorResponse(
                                HttpStatus.BAD_REQUEST.value(),
                                "Bad Request",
                                ex.getMessage(),
                                request.getRequestURI(),
                                "INVALID_ARGUMENT");

                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
        }

        @ExceptionHandler(IllegalStateException.class)
        public ResponseEntity<ErrorResponse> handleIllegalStateException(
                        IllegalStateException ex,
                        HttpServletRequest request) {
                log.warn("Illegal state: {} at {}", ex.getMessage(), request.getRequestURI());

                ErrorResponse error = new ErrorResponse(
                                HttpStatus.CONFLICT.value(),
                                "Conflict",
                                ex.getMessage(),
                                request.getRequestURI(),
                                "INVALID_STATE");

                return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
        }

        @ExceptionHandler(AccessDeniedException.class)
        public ResponseEntity<ErrorResponse> handleAccessDeniedException(
                        AccessDeniedException ex,
                        HttpServletRequest request) {
                log.warn("Access denied: {} at {}", ex.getMessage(), request.getRequestURI());

                ErrorResponse error = new ErrorResponse(
                                HttpStatus.FORBIDDEN.value(),
                                "Forbidden",
                                "You don't have permission to access this resource",
                                request.getRequestURI(),
                                "ACCESS_DENIED");

                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(error);
        }

        @ExceptionHandler(AuthenticationException.class)
        public ResponseEntity<ErrorResponse> handleAuthenticationException(
                        AuthenticationException ex,
                        HttpServletRequest request) {
                log.warn("Authentication failed: {} at {}", ex.getMessage(), request.getRequestURI());

                ErrorResponse error = new ErrorResponse(
                                HttpStatus.UNAUTHORIZED.value(),
                                "Unauthorized",
                                "Authentication failed",
                                request.getRequestURI(),
                                "AUTHENTICATION_FAILED");

                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error);
        }

        @ExceptionHandler(MethodArgumentNotValidException.class)
        public ResponseEntity<ErrorResponse> handleValidationException(
                        MethodArgumentNotValidException ex,
                        HttpServletRequest request) {
                log.warn("Validation failed at {}: {}", request.getRequestURI(), ex.getMessage());

                java.util.Map<String, String> errors = new java.util.HashMap<>();
                ex.getBindingResult().getFieldErrors()
                                .forEach(error -> errors.put(error.getField(), error.getDefaultMessage()));

                ErrorResponse error = new ErrorResponse(
                                HttpStatus.BAD_REQUEST.value(),
                                "Validation Error",
                                "Input validation failed",
                                request.getRequestURI(),
                                errors);

                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
        }

        @ExceptionHandler(HttpMessageNotReadableException.class)
        public ResponseEntity<ErrorResponse> handleHttpMessageNotReadableException(
                        HttpMessageNotReadableException ex,
                        HttpServletRequest request) {
                log.warn("Malformed request at {}: {}", request.getRequestURI(), ex.getMessage());

                ErrorResponse error = new ErrorResponse(
                                HttpStatus.BAD_REQUEST.value(),
                                "Bad Request",
                                "Malformed JSON request",
                                request.getRequestURI(),
                                "MALFORMED_REQUEST");

                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
        }

        /**
         * Recurso inexistente o de otra empresa: 404, sin distinguir entre ambos casos
         * para no revelar qué ids existen en otros tenants.
         */
        @ExceptionHandler({ com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException.class,
                        com.casrusil.siierpai.modules.invoicing.domain.exception.InvoiceNotFoundException.class })
        public ResponseEntity<ErrorResponse> handleNotFound(
                        DomainException ex,
                        HttpServletRequest request) {
                log.warn("Not found: {} at {}", ex.getMessage(), request.getRequestURI());
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(
                                HttpStatus.NOT_FOUND.value(),
                                "Not Found",
                                ex.getMessage(),
                                request.getRequestURI(),
                                "NOT_FOUND"));
        }

        @ExceptionHandler(com.casrusil.siierpai.modules.sso.application.service.AuthService.InvalidCredentialsException.class)
        public ResponseEntity<ErrorResponse> handleInvalidCredentials(
                        DomainException ex,
                        HttpServletRequest request) {
                log.warn("Invalid credentials at {}", request.getRequestURI());
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorResponse(
                                HttpStatus.UNAUTHORIZED.value(),
                                "Unauthorized",
                                ex.getMessage(),
                                request.getRequestURI(),
                                "INVALID_CREDENTIALS"));
        }

        /**
         * Excepciones propias de Spring MVC que ya traen su código HTTP
         * (ruta inexistente 404, método no permitido 405, ResponseStatusException 429, etc.).
         * Antes caían en el handler genérico y respondían 500.
         */
        @ExceptionHandler({ org.springframework.web.servlet.resource.NoResourceFoundException.class,
                        org.springframework.web.HttpRequestMethodNotSupportedException.class,
                        org.springframework.web.HttpMediaTypeNotSupportedException.class,
                        org.springframework.web.bind.MissingServletRequestParameterException.class,
                        org.springframework.web.bind.MissingRequestHeaderException.class,
                        org.springframework.web.server.ResponseStatusException.class })
        public ResponseEntity<ErrorResponse> handleSpringErrorResponse(
                        Exception ex,
                        HttpServletRequest request) {
                org.springframework.http.HttpStatusCode status = ((org.springframework.web.ErrorResponse) ex).getStatusCode();
                String reason = ex instanceof org.springframework.web.server.ResponseStatusException rse && rse.getReason() != null
                                ? rse.getReason()
                                : ex.getMessage();
                log.warn("HTTP {} at {}: {}", status.value(), request.getRequestURI(), reason);
                HttpStatus resolved = HttpStatus.resolve(status.value());
                return ResponseEntity.status(status).body(new ErrorResponse(
                                status.value(),
                                resolved != null ? resolved.getReasonPhrase() : "Error",
                                reason,
                                request.getRequestURI(),
                                "HTTP_" + status.value()));
        }

        @ExceptionHandler(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class)
        public ResponseEntity<ErrorResponse> handleTypeMismatch(
                        org.springframework.web.method.annotation.MethodArgumentTypeMismatchException ex,
                        HttpServletRequest request) {
                log.warn("Type mismatch for '{}' at {}", ex.getName(), request.getRequestURI());
                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ErrorResponse(
                                HttpStatus.BAD_REQUEST.value(),
                                "Bad Request",
                                "Parámetro inválido: " + ex.getName(),
                                request.getRequestURI(),
                                "INVALID_ARGUMENT"));
        }

        /** Una fecha o período mal escrito en un parámetro es un error del cliente, no del servidor. */
        @ExceptionHandler(java.time.format.DateTimeParseException.class)
        public ResponseEntity<ErrorResponse> handleDateTimeParse(
                        java.time.format.DateTimeParseException ex,
                        HttpServletRequest request) {
                log.warn("Invalid date '{}' at {}", ex.getParsedString(), request.getRequestURI());
                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ErrorResponse(
                                HttpStatus.BAD_REQUEST.value(),
                                "Bad Request",
                                "Fecha o período inválido: use AAAA-MM-DD o AAAA-MM.",
                                request.getRequestURI(),
                                "INVALID_ARGUMENT"));
        }

        @ExceptionHandler(Exception.class)
        public ResponseEntity<ErrorResponse> handleGenericException(
                        Exception ex,
                        HttpServletRequest request) {
                log.error("Unexpected error at {}: {}", request.getRequestURI(), ex.getMessage(), ex);

                ErrorResponse error = new ErrorResponse(
                                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                                "Internal Server Error",
                                "An unexpected error occurred. Please try again later.",
                                request.getRequestURI(),
                                "INTERNAL_ERROR");

                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
        }
}
