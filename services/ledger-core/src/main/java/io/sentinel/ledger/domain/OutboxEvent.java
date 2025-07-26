package io.sentinel.ledger.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "outbox_events")
public class OutboxEvent {

    @Id
    private UUID id;

    @Column(name = "aggregate_type", nullable = false, length = 64)
    private String aggregateType;

    @Column(name = "aggregate_id", nullable = false)
    private UUID aggregateId;

    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false, columnDefinition = "jsonb")
    private String payload;

    @Column(name = "published_at")
    private OffsetDateTime publishedAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "retry_count", nullable = false)
    private int retryCount;

    @Column(name = "last_error", length = 1024)
    private String lastError;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "next_attempt_at", nullable = false)
    private OffsetDateTime nextAttemptAt;

    @Column(name = "last_attempt_at")
    private OffsetDateTime lastAttemptAt;

    protected OutboxEvent() {}

    public OutboxEvent(UUID id, String aggregateType, UUID aggregateId, String eventType, String payload) {
        this.id = id;
        this.aggregateType = aggregateType;
        this.aggregateId = aggregateId;
        this.eventType = eventType;
        this.payload = payload;
        this.createdAt = OffsetDateTime.now();
        this.retryCount = 0;
        this.attemptCount = 0;
        this.status = "PENDING";
        this.nextAttemptAt = this.createdAt;
    }

    public UUID getId() { return id; }
    public UUID getAggregateId() { return aggregateId; }
    public String getPayload() { return payload; }
    public String getStatus() { return status; }
    public int getAttemptCount() { return attemptCount; }
    public OffsetDateTime getNextAttemptAt() { return nextAttemptAt; }

    public void markInFlight() {
        this.status = "IN_FLIGHT";
        this.attemptCount++;
        this.retryCount = this.attemptCount;
        this.lastAttemptAt = OffsetDateTime.now();
    }

    public void markPublished() {
        this.status = "PUBLISHED";
        this.publishedAt = OffsetDateTime.now();
        this.lastError = null;
        this.nextAttemptAt = this.publishedAt;
    }

    public void recordFailure(String errorMessage) {
        this.lastError = errorMessage == null
            ? "Unknown publishing failure"
            : errorMessage.substring(0, Math.min(errorMessage.length(), 1024));
        this.status = "FAILED";

        long delaySeconds = Math.min(300, 2L * (long) Math.pow(2, Math.min(attemptCount, 8)));
        this.nextAttemptAt = OffsetDateTime.now().plusSeconds(delaySeconds);
    }
}
