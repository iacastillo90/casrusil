package com.casrusil.siierpai.modules.sso.infrastructure.security;

import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Estado vigente de cada usuario autenticado, con una caché corta en memoria.
 *
 * <p>Un JWT sigue siendo válido hasta que vence aunque el usuario haya sido desactivado
 * o haya cambiado de rol. El filtro de seguridad consulta aquí, en cada petición, si el
 * usuario sigue activo, si sigue en la empresa del token y cuál es su rol actual.
 * La caché evita ir a la base en cada llamada; un cambio de estado se nota a más tardar
 * en {@code app.security.user-status-ttl} (60 segundos por defecto).
 */
@Component
public class ActiveUserCache {

    /** Lo mínimo que el filtro necesita saber del usuario. */
    public record Snapshot(boolean active, CompanyId companyId, UserRole role) {
    }

    private record Entry(Optional<Snapshot> snapshot, Instant expiresAt) {
    }

    private static final int MAX_ENTRIES = 10_000;

    private final UserRepository userRepository;
    private final Duration ttl;
    private final Clock clock;
    private final ConcurrentHashMap<UserId, Entry> cache = new ConcurrentHashMap<>();

    @org.springframework.beans.factory.annotation.Autowired
    public ActiveUserCache(UserRepository userRepository,
            @Value("${app.security.user-status-ttl:60s}") Duration ttl) {
        this(userRepository, ttl, Clock.systemUTC());
    }

    ActiveUserCache(UserRepository userRepository, Duration ttl, Clock clock) {
        this.userRepository = userRepository;
        this.ttl = ttl;
        this.clock = clock;
    }

    /** Estado actual del usuario, o vacío si ya no existe. */
    public Optional<Snapshot> lookup(UserId userId) {
        Instant now = clock.instant();
        Entry entry = cache.get(userId);
        if (entry != null && entry.expiresAt().isAfter(now)) {
            return entry.snapshot();
        }
        Optional<Snapshot> snapshot = userRepository.findById(userId).map(ActiveUserCache::toSnapshot);
        if (cache.size() >= MAX_ENTRIES) {
            cache.entrySet().removeIf(e -> !e.getValue().expiresAt().isAfter(now));
            if (cache.size() >= MAX_ENTRIES) {
                cache.clear();
            }
        }
        cache.put(userId, new Entry(snapshot, now.plus(ttl)));
        return snapshot;
    }

    /** Olvida el estado guardado de un usuario (por ejemplo, al desactivarlo o cambiarle el rol). */
    public void evict(UserId userId) {
        cache.remove(userId);
    }

    private static Snapshot toSnapshot(User user) {
        return new Snapshot(user.isActive(), user.getCompanyId(), user.getRole());
    }
}
