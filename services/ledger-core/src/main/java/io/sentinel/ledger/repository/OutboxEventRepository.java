package io.sentinel.ledger.repository;

import io.sentinel.ledger.domain.OutboxEvent;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    @Query(value = """
        SELECT *
        FROM outbox_events
        WHERE status IN ('PENDING', 'FAILED')
          AND next_attempt_at <= :now
          AND attempt_count < :maxAttempts
        ORDER BY created_at ASC
        FOR UPDATE SKIP LOCKED
        LIMIT :limit
        """, nativeQuery = true)
    List<OutboxEvent> claimPendingBatch(
        @Param("limit") int limit,
        @Param("now") OffsetDateTime now,
        @Param("maxAttempts") int maxAttempts
    );
}
