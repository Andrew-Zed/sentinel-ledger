package io.sentinel.ledger.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class OutboxEventTest {

    private final OutboxEvent event = new OutboxEvent(
        UUID.randomUUID(),
        "JOURNAL_ENTRY",
        UUID.randomUUID(),
        "JOURNAL_POSTED",
        "{\"journalId\":\"123\"}"
    );

    @Test
    void startsPendingAndCanBePublished() {
        assertEquals("PENDING", event.getStatus());

        event.markInFlight();
        assertEquals("IN_FLIGHT", event.getStatus());
        assertEquals(1, event.getAttemptCount());

        event.markPublished();
        assertEquals("PUBLISHED", event.getStatus());
        assertEquals(1, event.getAttemptCount());
    }

    @Test
    void recordsFailureAndSchedulesRetry() {
        event.markInFlight();
        event.recordFailure("Kafka unavailable");

        assertEquals("FAILED", event.getStatus());
        assertEquals(1, event.getAttemptCount());
        assertNotNull(event.getNextAttemptAt());
    }
}
