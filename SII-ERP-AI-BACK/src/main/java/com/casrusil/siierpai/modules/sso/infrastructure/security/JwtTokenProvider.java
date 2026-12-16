package com.casrusil.siierpai.modules.sso.infrastructure.security;

import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.Key;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Component
public class JwtTokenProvider {

    private final Key key;
    private final long expirationMillis;

    /** HS256 exige una clave de al menos 256 bits (32 bytes). */
    static final int MIN_SECRET_BYTES = 32;

    public JwtTokenProvider(
            @Value("${jwt.secret:}") String secret,
            @Value("${jwt.expiration:3600000}") long expirationMillis) {
        // Falla al arrancar si el secreto falta, es corto o es un valor de ejemplo. Antes se
        // generaba una clave aleatoria por instancia: los tokens dejaban de valer en cada
        // reinicio y entre réplicas, y el problema pasaba inadvertido.
        byte[] bytes = secret == null ? new byte[0] : secret.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES || secret.contains("__") || secret.startsWith("default")) {
            throw new IllegalStateException("JWT_SECRET no configurado o inseguro: defina un secreto aleatorio de al"
                    + " menos " + MIN_SECRET_BYTES + " bytes (por ejemplo: openssl rand -hex 64).");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.expirationMillis = expirationMillis;
    }

    public String generateToken(UserId userId, CompanyId companyId, UserRole role) {
        Instant now = Instant.now();
        Instant expiry = now.plusMillis(expirationMillis);

        return Jwts.builder()
                .setSubject(userId.getValue().toString())
                .claim("companyId", companyId.getValue().toString())
                .claim("role", role.name())
                .setIssuedAt(Date.from(now))
                .setExpiration(Date.from(expiry))
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
    }

    public boolean validateToken(String token) {
        try {
            Jwts.parserBuilder().setSigningKey(key).build().parseClaimsJws(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }

    public Claims getClaims(String token) {
        return Jwts.parserBuilder().setSigningKey(key).build().parseClaimsJws(token).getBody();
    }

    public UserId getUserIdFromToken(String token) {
        Claims claims = getClaims(token);
        return new UserId(UUID.fromString(claims.getSubject()));
    }

    public CompanyId getCompanyIdFromToken(String token) {
        Claims claims = getClaims(token);
        return new CompanyId(UUID.fromString(claims.get("companyId", String.class)));
    }

    /**
     * @return la fecha de expiración del token (para calcular el TTL de la blacklist).
     */
    public Date getExpiration(String token) {
        return getClaims(token).getExpiration();
    }

    /**
     * @return la vida configurada del token en milisegundos (para la cookie de sesión).
     */
    public long getExpirationMillis() {
        return expirationMillis;
    }
}
