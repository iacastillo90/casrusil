package com.casrusil.siierpai.modules.sso.infrastructure.web;

import com.casrusil.siierpai.modules.sso.application.dto.AuthResult;
import com.casrusil.siierpai.modules.sso.application.service.AuthService;
import com.casrusil.siierpai.modules.sso.infrastructure.security.JwtTokenProvider;
import com.casrusil.siierpai.modules.sso.infrastructure.security.LoginRateLimiter;
import com.casrusil.siierpai.modules.sso.infrastructure.security.SecurityFilter;
import com.casrusil.siierpai.modules.sso.infrastructure.security.TokenBlacklistService;
import com.casrusil.siierpai.modules.sso.infrastructure.web.dto.AuthResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;

/**
 * Controlador REST para autenticación pública.
 *
 * <p>
 * Maneja registro, login y logout. El token JWT se entrega como cookie
 * {@code HttpOnly} (no accesible por JavaScript, mitiga XSS) además de en el
 * cuerpo de la respuesta para clientes de API. Aplica rate limiting anti
 * fuerza-bruta por IP.
 *
 * <h2>Endpoints:</h2>
 * <ul>
 * <li>{@code POST /api/v1/auth/register}: Registrar nueva empresa.</li>
 * <li>{@code POST /api/v1/auth/login}: Iniciar sesión.</li>
 * <li>{@code POST /api/v1/auth/logout}: Cerrar sesión (revoca el token).</li>
 * </ul>
 *
 * @see AuthService
 * @since 1.0
 */
@RestController
@RequestMapping({ "/api/v1/auth", "/auth" })
public class AuthController {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AuthController.class);

    private final AuthService authService;
    private final LoginRateLimiter loginRateLimiter;
    private final TokenBlacklistService tokenBlacklistService;
    private final JwtTokenProvider jwtTokenProvider;

    /** true en producción para exigir HTTPS en la cookie (Secure). */
    @Value("${security.cookie.secure:false}")
    private boolean cookieSecure;

    @Value("${security.cookie.same-site:Strict}")
    private String cookieSameSite;

    public AuthController(AuthService authService,
            LoginRateLimiter loginRateLimiter,
            TokenBlacklistService tokenBlacklistService,
            JwtTokenProvider jwtTokenProvider) {
        this.authService = authService;
        this.loginRateLimiter = loginRateLimiter;
        this.tokenBlacklistService = tokenBlacklistService;
        this.jwtTokenProvider = jwtTokenProvider;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request,
            HttpServletRequest httpRequest) {
        String clientId = clientIdentifier(httpRequest);
        enforceRateLimit(clientId);
        try {
            AuthResult result = authService.registerCompany(
                    request.rut(), request.razonSocial(), request.adminEmail(), request.adminPassword());
            loginRateLimiter.reset(clientId);
            return okWithCookie(result);
        } catch (RuntimeException e) {
            loginRateLimiter.recordFailedAttempt(clientId);
            throw e;
        }
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        String clientId = clientIdentifier(httpRequest);
        // También por cuenta: un atacante con muchas IP sigue limitado contra un mismo correo.
        String accountId = accountIdentifier(request.email());
        enforceRateLimit(clientId);
        enforceRateLimit(accountId);
        try {
            AuthResult result = authService.login(request.email(), request.password());
            loginRateLimiter.reset(clientId);
            loginRateLimiter.reset(accountId);
            return okWithCookie(result);
        } catch (RuntimeException e) {
            loginRateLimiter.recordFailedAttempt(clientId);
            loginRateLimiter.recordFailedAttempt(accountId);
            throw e;
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest httpRequest) {
        String token = extractToken(httpRequest);
        if (token != null && jwtTokenProvider.validateToken(token)) {
            tokenBlacklistService.blacklist(token, jwtTokenProvider.getExpiration(token));
        }
        // Cookie vacía y expirada para borrarla en el navegador.
        ResponseCookie cleared = baseCookie("", Duration.ZERO).build();
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cleared.toString())
                .build();
    }

    // ----------------------------------------------------------------------

    private void enforceRateLimit(String clientId) {
        if (loginRateLimiter.isBlocked(clientId)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Demasiados intentos. Intenta nuevamente más tarde.");
        }
    }

    private ResponseEntity<AuthResponse> okWithCookie(AuthResult result) {
        ResponseCookie cookie = baseCookie(result.token(),
                Duration.ofMillis(jwtTokenProvider.getExpirationMillis())).build();
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(mapToResponse(result));
    }

    private ResponseCookie.ResponseCookieBuilder baseCookie(String value, Duration maxAge) {
        return ResponseCookie.from(SecurityFilter.ACCESS_TOKEN_COOKIE, value)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(cookieSameSite)
                .path("/")
                .maxAge(maxAge);
    }

    private String extractToken(HttpServletRequest request) {
        String bearer = request.getHeader("Authorization");
        if (bearer != null && bearer.startsWith("Bearer ")) {
            return bearer.substring(7);
        }
        if (request.getCookies() != null) {
            for (jakarta.servlet.http.Cookie c : request.getCookies()) {
                if (SecurityFilter.ACCESS_TOKEN_COOKIE.equals(c.getName())) {
                    return c.getValue();
                }
            }
        }
        return null;
    }

    /** Identificador para rate limiting: IP del cliente (respeta X-Forwarded-For). */
    // IP de la conexión, no X-Forwarded-For (falsificable). Ver RateLimitFilter.
    private String clientIdentifier(HttpServletRequest request) {
        return "ip:" + request.getRemoteAddr();
    }

    private static String accountIdentifier(String email) {
        return "email:" + (email == null ? "" : email.trim().toLowerCase(java.util.Locale.ROOT));
    }

    private AuthResponse mapToResponse(AuthResult result) {
        return new AuthResponse(
                result.token(),
                result.user().getId().getValue(),
                result.user().getEmail(),
                result.company().getId().getValue(),
                result.company().getRazonSocial(),
                result.user().getRole().name());
    }

    public record RegisterRequest(
            @NotBlank String rut,
            @NotBlank @jakarta.validation.constraints.Size(max = 200) String razonSocial,
            @NotBlank @Email String adminEmail,
            // BCrypt solo usa los primeros 72 bytes: más largo da una falsa sensación de seguridad.
            @NotBlank @jakarta.validation.constraints.Size(min = 8, max = 72) String adminPassword,
            // Declaración de quien registra: es representante legal o está facultado por la empresa.
            @jakarta.validation.constraints.NotNull(message = "Debes declarar que estás facultado para registrar esta empresa")
            @jakarta.validation.constraints.AssertTrue(message = "Debes declarar que estás facultado para registrar esta empresa")
            Boolean declaresAuthority) {
    }

    public record LoginRequest(@NotBlank String email, @NotBlank String password) {
    }
}
