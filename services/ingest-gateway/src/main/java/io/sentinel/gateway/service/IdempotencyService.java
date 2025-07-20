package io.sentinel.gateway.service;

import io.sentinel.gateway.domain.IdempotencyRecord;
import io.sentinel.gateway.repository.IdempotencyRepository;
import io.sentinel.gateway.service.IdempotencyCacheService.CachedIdempotencyEntry;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IdempotencyService {

    private final IdempotencyRepository repository;
    private final IdempotencyCacheService cacheService;

    public IdempotencyService(IdempotencyRepository repository, IdempotencyCacheService cacheService) {
        this.repository = repository;
        this.cacheService = cacheService;
    }

    public String hashPayload(String rawBody) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawBody.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    @Transactional
    public ReservationResult reserve(String key, String requestHash) {
        Optional<CachedIdempotencyEntry> cached = cacheService.get(key);
        if (cached.isPresent()) {
            CachedIdempotencyEntry entry = cached.get();
            if (!entry.requestHash().equals(requestHash)) {
                return ReservationResult.payloadMismatch();
            }
            return ReservationResult.replay(entry.responseStatus(), entry.responseBody());
        }

        Optional<IdempotencyRecord> existing = repository.findById(key);
        if (existing.isPresent()) {
            ReservationResult result = evaluateExisting(existing.get(), requestHash);
            if (result.state() == ReservationResult.State.REPLAY) {
                cacheService.putCompleted(key, requestHash, result.status(), result.body());
            }
            return result;
        }

        try {
            repository.saveAndFlush(new IdempotencyRecord(key, requestHash));
            return ReservationResult.acquired();
        } catch (DataIntegrityViolationException ex) {
            IdempotencyRecord concurrent = repository.findById(key)
                .orElseThrow(() -> ex);
            return evaluateExisting(concurrent, requestHash);
        }
    }

    @Transactional
    public void complete(String key, int status, String responseBody) {
        IdempotencyRecord record = repository.findById(key)
            .orElseThrow(() -> new IllegalStateException("Missing idempotency key: " + key));
        record.markCompleted(status, responseBody);
        repository.save(record);
        cacheService.putCompleted(key, record.getRequestHash(), status, responseBody);
    }

    @Transactional
    public void fail(String key, int status, String responseBody) {
        IdempotencyRecord record = repository.findById(key)
            .orElseThrow(() -> new IllegalStateException("Missing idempotency key: " + key));
        record.markFailed(status, responseBody);
        repository.save(record);
        cacheService.evict(key);
    }

    private ReservationResult evaluateExisting(IdempotencyRecord record, String requestHash) {
        if (!record.getRequestHash().equals(requestHash)) {
            return ReservationResult.payloadMismatch();
        }
        if ("IN_PROGRESS".equals(record.getStatus())) {
            return ReservationResult.inProgress();
        }
        return ReservationResult.replay(record.getResponseStatus(), record.getResponseBody());
    }

    public record ReservationResult(
        State state,
        Integer status,
        String body
    ) {
        public enum State { ACQUIRED, REPLAY, IN_PROGRESS, PAYLOAD_MISMATCH }

        public static ReservationResult acquired() {
            return new ReservationResult(State.ACQUIRED, null, null);
        }
        public static ReservationResult replay(Integer status, String body) {
            return new ReservationResult(State.REPLAY, status, body);
        }
        public static ReservationResult inProgress() {
            return new ReservationResult(State.IN_PROGRESS, null, null);
        }
        public static ReservationResult payloadMismatch() {
            return new ReservationResult(State.PAYLOAD_MISMATCH, null, null);
        }
    }
}
