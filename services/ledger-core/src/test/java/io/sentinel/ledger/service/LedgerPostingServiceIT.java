package io.sentinel.ledger.service;

import static org.junit.jupiter.api.Assertions.*;

import io.sentinel.ledger.domain.Account;
import io.sentinel.ledger.repository.AccountRepository;
import io.sentinel.ledger.repository.OutboxEventRepository;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers
class LedgerPostingServiceIT {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
        .withDatabaseName("sentinel_ledger_test")
        .withUsername("sentinel")
        .withPassword("sentinel_test");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.flyway.baseline-on-migrate", () -> "true");
    }

    @Autowired
    AccountRepository accountRepository;

    @Autowired
    OutboxEventRepository outboxEventRepository;

    @Autowired
    LedgerPostingService postingService;

    @Test
    void postsBalancedJournalAndWritesOutboxEvent() {
        Account asset = accountRepository.save(
            new Account(UUID.randomUUID(), "ACC-ASSET-1", "ASSET", "NGN", 100_000L)
        );
        Account revenue = accountRepository.save(
            new Account(UUID.randomUUID(), "ACC-REV-1", "REVENUE", "NGN", 0L)
        );

        UUID journalId = postingService.postJournal(
            "REF-001",
            "Settlement fee",
            List.of(
                new PostingLeg(asset.getId(), "DEBIT", 25_000L, "NGN"),
                new PostingLeg(revenue.getId(), "CREDIT", 25_000L, "NGN")
            )
        );

        assertNotNull(journalId);
        assertEquals(125_000L, accountRepository.findById(asset.getId()).orElseThrow().getBalanceMinor());
        assertEquals(25_000L, accountRepository.findById(revenue.getId()).orElseThrow().getBalanceMinor());
        assertTrue(outboxEventRepository.count() >= 1);
    }

    @Test
    void rejectsUnbalancedJournal() {
        Account a = accountRepository.save(new Account(UUID.randomUUID(), "ACC-A", "ASSET", "NGN", 10_000L));
        Account b = accountRepository.save(new Account(UUID.randomUUID(), "ACC-B", "LIABILITY", "NGN", 10_000L));

        assertThrows(IllegalArgumentException.class, () -> postingService.postJournal(
            "REF-UNBALANCED",
            "Bad journal",
            List.of(
                new PostingLeg(a.getId(), "DEBIT", 5_000L, "NGN"),
                new PostingLeg(b.getId(), "CREDIT", 4_000L, "NGN")
            )
        ));
    }

    @Test
    void concurrentBidirectionalTransfersDoNotDeadlockOrDrift() throws Exception {
        Account accA = accountRepository.save(new Account(UUID.randomUUID(), "ACC-CONC-A", "ASSET", "NGN", 1_000_000L));
        Account accB = accountRepository.save(new Account(UUID.randomUUID(), "ACC-CONC-B", "ASSET", "NGN", 1_000_000L));

        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Callable<UUID>> tasks = new java.util.ArrayList<>();
        for (int i = 0; i < 20; i++) {
            final int idx = i;
            boolean aToB = (i % 2 == 0);
            tasks.add(() -> postingService.postJournal(
                "REF-CONC-" + idx,
                "Concurrent transfer",
                List.of(
                    new PostingLeg(aToB ? accA.getId() : accB.getId(), "DEBIT", 1_000L, "NGN"),
                    new PostingLeg(aToB ? accB.getId() : accA.getId(), "CREDIT", 1_000L, "NGN")
                )
            ));
        }

        List<Future<UUID>> futures = pool.invokeAll(tasks);
        pool.shutdown();
        for (Future<UUID> future : futures) {
            assertNotNull(future.get());
        }

        long finalA = accountRepository.findById(accA.getId()).orElseThrow().getBalanceMinor();
        long finalB = accountRepository.findById(accB.getId()).orElseThrow().getBalanceMinor();
        assertEquals(2_000_000L, finalA + finalB);
    }
}
