package com.casrusil.siierpai.shared.infrastructure.cache;

import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * Configuración de Redis para caché distribuida del SII-ERP.
 *
 * <p><b>Conexión (B25).</b> La conexión la arma Spring Boot desde las propiedades
 * estándar {@code spring.data.redis.*} (host, port, password, url, ssl, timeout…).
 * Esta clase ya no define su propio {@code RedisConnectionFactory}: antes leía
 * {@code spring.redis.*} (nombre de Spring Boot 2) y, si faltaba, apuntaba a
 * {@code sii-redis:6379}, de modo que {@code spring.data.redis.*} no tenía efecto.
 * Los valores por defecto y las variables {@code REDIS_HOST}/{@code REDIS_PORT}/
 * {@code REDIS_PASSWORD} se resuelven en {@code application.properties}.</p>
 *
 * <p><b>Sin Redis (B21).</b> La caché es una optimización: si Redis no responde,
 * {@link TolerantCacheErrorHandler} registra el problema y el método cacheado se
 * ejecuta igual, en vez de propagar un 500. Las funciones de seguridad que dependen
 * de Redis (blacklist de tokens y rate limit de login) no pasan por aquí: siguen su
 * propia política {@code security.redis.fail-closed}.</p>
 *
 * <p>Cachés con TTL propio:
 * <ul>
 *   <li><b>invoices</b>: listado de facturas por empresa — 5 minutos</li>
 *   <li><b>products</b>: productos del inventario — 10 minutos</li>
 *   <li><b>ai-responses</b>: respuestas de IA — 24 horas</li>
 *   <li><b>default</b>: 30 minutos</li>
 * </ul>
 * Los indicadores económicos ya no usan esta caché: se guardan en la base con su
 * fecha (B24, tabla {@code economic_indicator_values}).</p>
 *
 * @since 1.0
 */
@Configuration
@EnableCaching
public class RedisConfig implements CachingConfigurer {

    @Bean
    public RedisTemplate<String, Object> redisTemplate(RedisConnectionFactory connectionFactory) {
        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);
        template.setKeySerializer(new StringRedisSerializer());
        template.setHashKeySerializer(new StringRedisSerializer());
        template.setValueSerializer(new GenericJackson2JsonRedisSerializer());
        template.setHashValueSerializer(new GenericJackson2JsonRedisSerializer());
        template.afterPropertiesSet();
        return template;
    }

    @Bean
    public CacheManager cacheManager(RedisConnectionFactory connectionFactory) {
        // Configuración base: JSON serialization + TTL de 30 min por defecto
        RedisCacheConfiguration defaultConfig = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofMinutes(30))
                .serializeKeysWith(RedisSerializationContext.SerializationPair.fromSerializer(new StringRedisSerializer()))
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(new GenericJackson2JsonRedisSerializer()))
                .disableCachingNullValues();

        Map<String, RedisCacheConfiguration> cacheConfigs = new HashMap<>();
        cacheConfigs.put("invoices", defaultConfig.entryTtl(Duration.ofMinutes(5)));
        cacheConfigs.put("products", defaultConfig.entryTtl(Duration.ofMinutes(10)));
        cacheConfigs.put("ai-responses", defaultConfig.entryTtl(Duration.ofHours(24)));

        return RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(defaultConfig)
                .withInitialCacheConfigurations(cacheConfigs)
                .transactionAware()
                .build();
    }

    /** Un fallo de Redis en una operación de caché no tumba la petición (B21). */
    @Override
    public CacheErrorHandler errorHandler() {
        return new TolerantCacheErrorHandler();
    }
}
