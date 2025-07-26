package io.sentinel.gateway.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import io.sentinel.gateway.domain.IdempotencyRecord;
import io.sentinel.gateway.repository.IdempotencyRepository;
import io.sentinel.gateway.service.IdempotencyCacheService.CachedIdempotencyEntry;
import io.sentinel.gateway.service.IdempotencyService.ReservationResult;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class IdempotencyServiceTest {

    @Mock
    IdempotencyRepository repository;

    @Mock
    IdempotencyCacheService cacheService;

    IdempotencyService service;

    @BeforeEach
    void setUp() {
        service = new IdempotencyService(repository, cacheService);
    }

    @Test
    void replaysFromRedisWithoutHittingDatabase() {
        String payload = "{\"reference\":\"TX-1\"}";
        String hash = service.hashPayload(payload);
        when(cacheService.get("default", "k-1")).thenReturn(
            Optional.of(new CachedIdempotencyEntry(hash, 201, "{\"journalId\":\"123\"}"))
        );

        ReservationResult result = service.reserve("default", "k-1", hash);

        assertEquals(ReservationResult.State.REPLAY, result.state());
        assertEquals(201, result.status());
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsPayloadMismatchOnCacheHit() {
        String hashA = service.hashPayload("{\"amount\":100}");
        String hashB = service.hashPayload("{\"amount\":200}");
        when(cacheService.get("default", "k-2")).thenReturn(
            Optional.of(new CachedIdempotencyEntry(hashA, 201, "{}"))
        );

        ReservationResult result = service.reserve("default", "k-2", hashB);

        assertEquals(ReservationResult.State.PAYLOAD_MISMATCH, result.state());
        verifyNoInteractions(repository);
    }

    @Test
    void returnsInProgressWhenDbRowIsStillActive() {
        String hash = service.hashPayload("{\"amount\":100}");
        IdempotencyRecord active = new IdempotencyRecord("default", "k-3", hash);
        when(cacheService.get("default", "k-3")).thenReturn(Optional.empty());
        when(repository.findById(any())).thenReturn(Optional.of(active));

        ReservationResult result = service.reserve("default", "k-3", hash);

        assertEquals(ReservationResult.State.IN_PROGRESS, result.state());
        verify(repository, never()).saveAndFlush(any());
    }
}
