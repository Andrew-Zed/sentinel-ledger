package io.sentinel.reconciliation.service;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class ReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationService.class);

    private final JdbcTemplate jdbcTemplate;
    private final int staleIdempotencyMinutes;
    private final int staleOutboxMinutes;

    public ReconciliationService(
        JdbcTemplate jdbcTemplate,
        @Value("${sentinel.reconciliation.stale-idempotency-minutes:5}") int staleIdempotencyMinutes,
        @Value("${sentinel.reconciliation.stale-outbox-minutes:2}") int staleOutboxMinutes
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.staleIdempotencyMinutes = staleIdempotencyMinutes;
        this.staleOutboxMinutes = staleOutboxMinutes;
    }

    @Scheduled(fixedDelayString = "${sentinel.reconciliation.fixed-delay-ms:60000}")
    public void scheduledRun() {
        ReconciliationReport report = runAudit();
        if (report.hasAnomalies()) {
            log.warn("Reconciliation detected anomalies: {}", report);
        } else {
            log.info("Reconciliation clean at {}", report.checkedAt());
        }
    }

    public ReconciliationReport runAudit() {
        List<Map<String, Object>> unbalancedJournals = jdbcTemplate.queryForList("""
            SELECT journal_id,
                   SUM(CASE WHEN direction = 'DEBIT' THEN amount_minor ELSE 0 END) AS total_debits,
                   SUM(CASE WHEN direction = 'CREDIT' THEN amount_minor ELSE 0 END) AS total_credits
            FROM journal_lines
            GROUP BY journal_id
            HAVING SUM(CASE WHEN direction = 'DEBIT' THEN amount_minor ELSE 0 END)
                <> SUM(CASE WHEN direction = 'CREDIT' THEN amount_minor ELSE 0 END)
            """);

        Integer staleIdempotencyCount = jdbcTemplate.queryForObject("""
            SELECT COUNT(*)
            FROM idempotency_keys
            WHERE status = 'IN_PROGRESS'
              AND created_at < NOW() - (? * INTERVAL '1 minute')
            """, Integer.class, staleIdempotencyMinutes);

        Integer staleOutboxCount = jdbcTemplate.queryForObject("""
            SELECT COUNT(*)
            FROM outbox_events
            WHERE status IN ('PENDING', 'FAILED')
              AND created_at < NOW() - (? * INTERVAL '1 minute')
            """, Integer.class, staleOutboxMinutes);

        return new ReconciliationReport(
            OffsetDateTime.now(),
            unbalancedJournals.size(),
            staleIdempotencyCount == null ? 0 : staleIdempotencyCount,
            staleOutboxCount == null ? 0 : staleOutboxCount,
            unbalancedJournals
        );
    }

    public record ReconciliationReport(
        OffsetDateTime checkedAt,
        int unbalancedJournalCount,
        int staleIdempotencyCount,
        int staleOutboxCount,
        List<Map<String, Object>> unbalancedJournals
    ) {
        public boolean hasAnomalies() {
            return unbalancedJournalCount > 0 || staleIdempotencyCount > 0 || staleOutboxCount > 0;
        }
    }
}
