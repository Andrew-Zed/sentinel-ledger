package io.sentinel.reconciliation.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

@ExtendWith(MockitoExtension.class)
class ReconciliationServiceTest {

    @Mock
    JdbcTemplate jdbcTemplate;

    ReconciliationService service;

    @BeforeEach
    void setUp() {
        service = new ReconciliationService(jdbcTemplate, 5, 2);
    }

    @Test
    void reportsCleanAudit() {
        when(jdbcTemplate.queryForList(any(String.class))).thenReturn(List.of());
        when(jdbcTemplate.queryForObject(any(String.class), eq(Integer.class), any()))
            .thenReturn(0);

        ReconciliationService.ReconciliationReport report = service.runAudit();

        assertFalse(report.hasAnomalies());
        assertEquals(0, report.unbalancedJournalCount());
        assertEquals(0, report.staleIdempotencyCount());
        assertEquals(0, report.staleOutboxCount());
    }

    @Test
    void reportsAllAnomalyTypes() {
        Map<String, Object> unbalanced = Map.of(
            "journal_id", "journal-1",
            "total_debits", 100L,
            "total_credits", 90L
        );
        when(jdbcTemplate.queryForList(any(String.class))).thenReturn(List.of(unbalanced));
        when(jdbcTemplate.queryForObject(any(String.class), eq(Integer.class), any()))
            .thenReturn(2, 3);

        ReconciliationService.ReconciliationReport report = service.runAudit();

        assertTrue(report.hasAnomalies());
        assertEquals(1, report.unbalancedJournalCount());
        assertEquals(2, report.staleIdempotencyCount());
        assertEquals(3, report.staleOutboxCount());
    }

    @Test
    void passesConfiguredStaleThresholdsToSql() {
        when(jdbcTemplate.queryForList(any(String.class))).thenReturn(List.of());
        when(jdbcTemplate.queryForObject(any(String.class), eq(Integer.class), any()))
            .thenReturn(0);

        service.runAudit();

        verify(jdbcTemplate).queryForObject(
            org.mockito.ArgumentMatchers.contains("INTERVAL '1 minute'"),
            eq(Integer.class),
            eq(5)
        );
        verify(jdbcTemplate).queryForObject(
            org.mockito.ArgumentMatchers.contains("INTERVAL '1 minute'"),
            eq(Integer.class),
            eq(2)
        );
    }
}
