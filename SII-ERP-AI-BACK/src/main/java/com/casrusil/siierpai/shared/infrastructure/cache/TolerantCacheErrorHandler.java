package com.casrusil.siierpai.shared.infrastructure.cache;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.interceptor.CacheErrorHandler;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Manejo de errores de caché que no propaga la excepción (B21).
 *
 * <p>Si Redis está caído, una lectura de caché cuenta como "no estaba" y el método
 * se ejecuta; una escritura o borrado fallido se ignora. El aviso se registra a lo
 * más una vez por minuto para no inundar el log mientras Redis siga caído.</p>
 */
public class TolerantCacheErrorHandler implements CacheErrorHandler {

    private static final Logger log = LoggerFactory.getLogger(TolerantCacheErrorHandler.class);
    private static final Duration LOG_EVERY = Duration.ofMinutes(1);

    private final AtomicReference<Instant> lastLogged = new AtomicReference<>(Instant.EPOCH);

    @Override
    public void handleCacheGetError(RuntimeException exception, Cache cache, Object key) {
        warn("leer", cache, exception);
    }

    @Override
    public void handleCachePutError(RuntimeException exception, Cache cache, Object key, Object value) {
        warn("guardar", cache, exception);
    }

    @Override
    public void handleCacheEvictError(RuntimeException exception, Cache cache, Object key) {
        warn("borrar", cache, exception);
    }

    @Override
    public void handleCacheClearError(RuntimeException exception, Cache cache) {
        warn("vaciar", cache, exception);
    }

    private void warn(String operation, Cache cache, RuntimeException exception) {
        Instant now = Instant.now();
        Instant previous = lastLogged.get();
        if (now.isAfter(previous.plus(LOG_EVERY)) && lastLogged.compareAndSet(previous, now)) {
            log.warn("Caché no disponible al {} en '{}' ({}); se sigue sin caché.",
                    operation, cache == null ? "?" : cache.getName(), exception.getClass().getSimpleName());
        } else {
            log.debug("Caché no disponible al {} en '{}'", operation, cache == null ? "?" : cache.getName(), exception);
        }
    }
}
