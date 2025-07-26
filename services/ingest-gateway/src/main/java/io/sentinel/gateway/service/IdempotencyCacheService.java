package io.sentinel.gateway.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class IdempotencyCacheService {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyCacheService.class);
    private static final String KEY_PREFIX = "sentinel:idempotency:";
    private static final Duration DEFAULT_TTL = Duration.ofHours(24);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public IdempotencyCacheService(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public Optional<CachedIdempotencyEntry> get(String clientId, String key) {
        try {
            String raw = redisTemplate.opsForValue().get(cacheKey(clientId, key));
            if (raw == null) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readValue(raw, CachedIdempotencyEntry.class));
        } catch (Exception ex) {
            log.warn("Redis idempotency read failed for key={}, falling back to PostgreSQL", key, ex);
            return Optional.empty();
        }
    }

    public void putCompleted(String clientId, String key, String requestHash, int responseStatus, String responseBody) {
        try {
            CachedIdempotencyEntry entry = new CachedIdempotencyEntry(requestHash, responseStatus, responseBody);
            String serialized = objectMapper.writeValueAsString(entry);
            redisTemplate.opsForValue().set(cacheKey(clientId, key), serialized, DEFAULT_TTL);
        } catch (JsonProcessingException ex) {
            log.warn("Failed to serialize idempotency cache entry for key={}", key, ex);
        } catch (Exception ex) {
            log.warn("Redis idempotency write failed for key={}", key, ex);
        }
    }

    public void evict(String clientId, String key) {
        try {
            redisTemplate.delete(cacheKey(clientId, key));
        } catch (Exception ex) {
            log.warn("Redis idempotency evict failed for key={}", key, ex);
        }
    }

    private String cacheKey(String clientId, String key) {
        return KEY_PREFIX + clientId + ":" + key;
    }

    public record CachedIdempotencyEntry(
        String requestHash,
        int responseStatus,
        String responseBody
    ) {}
}
