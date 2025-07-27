package io.sentinel.screening.service;

import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class ScreeningDecisionService {

    public String decide(long totalAmountMinor, long highValueThresholdMinor) {
        return totalAmountMinor >= highValueThresholdMinor
            ? "REVIEW_REQUIRED"
            : "APPROVED";
    }

    public Map<String, Object> decisionEvent(
        String journalId,
        long totalAmountMinor,
        String decision
    ) {
        return Map.of(
            "journalId", journalId,
            "decision", decision,
            "totalAmountMinor", totalAmountMinor
        );
    }
}
