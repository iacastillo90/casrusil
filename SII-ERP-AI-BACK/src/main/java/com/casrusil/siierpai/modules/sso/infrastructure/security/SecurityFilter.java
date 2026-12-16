package com.casrusil.siierpai.modules.sso.infrastructure.security;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Filtro de Seguridad para autenticación JWT.
 *
 * <p>Intercepta las peticiones HTTP para validar la presencia y corrección
 * del token JWT en el encabezado Authorization.
 *
 * <p>Si el token es válido:
 * <ul>
 * <li>Extrae la identidad del usuario, empresa y rol.</li>
 * <li>Configura el contexto de seguridad de Spring con las authorities reales
 *     (necesario para que {@code @PreAuthorize} funcione correctamente).</li>
 * <li>Inicializa el contexto de empresa (CompanyContext) para multi-tenancy.</li>
 * </ul>
 *
 * @see JwtTokenProvider
 * @see CompanyContext
 * @since 1.0
 */
@Component
public class SecurityFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(SecurityFilter.class);

    /** Nombre de la cookie httpOnly que transporta el JWT (flujo basado en cookie). */
    public static final String ACCESS_TOKEN_COOKIE = "access_token";

    private final JwtTokenProvider jwtTokenProvider;
    private final TokenBlacklistService tokenBlacklistService;
    private final ActiveUserCache activeUserCache;

    public SecurityFilter(JwtTokenProvider jwtTokenProvider, TokenBlacklistService tokenBlacklistService,
            ActiveUserCache activeUserCache) {
        this.jwtTokenProvider = jwtTokenProvider;
        this.tokenBlacklistService = tokenBlacklistService;
        this.activeUserCache = activeUserCache;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {

        // Pasar directamente las peticiones OPTIONS (CORS pre-flight)
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        // Rutas públicas de autenticación no requieren token
        if (request.getRequestURI().startsWith("/api/v1/auth/")) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = getTokenFromRequest(request);

        if (token != null && jwtTokenProvider.validateToken(token) && !tokenBlacklistService.isBlacklisted(token)) {
            CompanyId companyId;
            try {
                CompanyId tokenCompany = jwtTokenProvider.getCompanyIdFromToken(token);
                companyId = tokenCompany;
                var userId = jwtTokenProvider.getUserIdFromToken(token);

                // El token puede seguir vigente aunque el usuario haya sido desactivado, movido
                // de empresa o cambiado de rol: se revisa su estado actual (con caché corta).
                var current = activeUserCache.lookup(userId)
                        .filter(ActiveUserCache.Snapshot::active)
                        .filter(snapshot -> tokenCompany.equals(snapshot.companyId()));
                if (current.isEmpty()) {
                    log.info("Token rechazado en {}: el usuario ya no está activo en la empresa del token",
                            request.getRequestURI());
                    SecurityContextHolder.clearContext();
                    filterChain.doFilter(request, response);
                    return;
                }

                // El rol vigente (no el que quedó grabado en el token) define las authorities,
                // que es lo que usan @PreAuthorize("hasRole('ADMIN')") y similares.
                var role = current.get().role();
                List<SimpleGrantedAuthority> authorities = (role != null)
                        ? List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))
                        : List.of();

                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(userId, null, authorities);
                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            } catch (Exception e) {
                // Token mal formado o sin empresa: se sigue como anónimo y Spring Security decide.
                log.warn("Error procesando token JWT en {}: {}", request.getRequestURI(), e.getMessage());
                SecurityContextHolder.clearContext();
                filterChain.doFilter(request, response);
                return;
            }

            // Inicializar CompanyContext con ScopedValue para multi-tenancy thread-safe.
            // La cadena se ejecuta una sola vez: una excepción aguas abajo se propaga tal cual
            // (antes se capturaba como "error de token" y la cadena se volvía a ejecutar sin sesión).
            try {
                ScopedValue.where(CompanyContext.COMPANY_ID, companyId)
                        .call(() -> {
                            filterChain.doFilter(request, response);
                            return null;
                        });
            } catch (IOException | ServletException | RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new ServletException(e);
            }
            return;
        }

        filterChain.doFilter(request, response);
    }

    /**
     * Extrae el token JWT del header Authorization (formato: "Bearer {token}").
     */
    private String getTokenFromRequest(HttpServletRequest request) {
        // 1. Preferir el header Authorization (clientes de API, integraciones).
        String bearerToken = request.getHeader("Authorization");
        if (bearerToken != null && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }
        // 2. Fallback a la cookie httpOnly (flujo del navegador/SPA).
        if (request.getCookies() != null) {
            for (jakarta.servlet.http.Cookie cookie : request.getCookies()) {
                if (ACCESS_TOKEN_COOKIE.equals(cookie.getName())) {
                    return cookie.getValue();
                }
            }
        }
        return null;
    }
}
