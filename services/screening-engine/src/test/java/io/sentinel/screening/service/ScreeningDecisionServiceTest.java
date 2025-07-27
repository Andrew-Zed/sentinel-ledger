package io.sentinel.screening.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;

class ScreeningDecisionServiceTest {

    private final ScreeningDecisionService service = new ScreeningDecisionService();

    @Test
    void approvesValueBelowThreshold() {
        assertEquals("APPROVED", service.decide(99_999_999L, 100_000_000L));
    }

    @Test
    void requiresReviewAtThreshold() {
        assertEquals("REVIEW_REQUIRED", service.decide(100_000_000L, 100_000_000L));
    }

    @Test
    void createsDecisionEvent() {
        Map<String, Object> event =
            service.decisionEvent("journal-123", 125_000L, "APPROVED");

        assertEquals("journal-123", event.get("journalId"));
        assertEquals("APPROVED", event.get("decision"));
        assertEquals(125_000L, event.get("totalAmountMinor"));
    }
}
