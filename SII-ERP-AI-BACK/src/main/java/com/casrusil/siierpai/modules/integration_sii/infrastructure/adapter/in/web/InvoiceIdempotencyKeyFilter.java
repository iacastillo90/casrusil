package com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.in.web;

import com.casrusil.siierpai.modules.invoicing.application.idempotency.IdempotencyKeyHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Lleva el encabezado {@code Idempotency-Key} de {@code POST /api/v1/invoices}
 * a {@link IdempotencyKeyHolder}, para que la creación del documento no
 * consuma dos folios ante un doble clic o un reintento (issue #40).
 */
@Component
public class InvoiceIdempotencyKeyFilter extends OncePerRequestFilter {

    public static final String HEADER = "Idempotency-Key";
    static final String PATH = "/api/v1/invoices";

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return !"POST".equalsIgnoreCase(request.getMethod())
                || !(PATH.equals(path) || (PATH + "/").equals(path));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            IdempotencyKeyHolder.set(request.getHeader(HEADER));
            chain.doFilter(request, response);
        } finally {
            IdempotencyKeyHolder.clear();
        }
    }
}
