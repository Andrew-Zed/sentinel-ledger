package io.sentinel.ledger.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.sentinel.ledger.domain.Account;
import io.sentinel.ledger.domain.JournalEntry;
import io.sentinel.ledger.domain.JournalLine;
import io.sentinel.ledger.domain.OutboxEvent;
import io.sentinel.ledger.repository.AccountRepository;
import io.sentinel.ledger.repository.JournalEntryRepository;
import io.sentinel.ledger.repository.JournalLineRepository;
import io.sentinel.ledger.repository.OutboxEventRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LedgerPostingService {

    private final AccountRepository accountRepository;
    private final JournalEntryRepository journalEntryRepository;
    private final JournalLineRepository journalLineRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    public LedgerPostingService(
        AccountRepository accountRepository,
        JournalEntryRepository journalEntryRepository,
        JournalLineRepository journalLineRepository,
        OutboxEventRepository outboxEventRepository,
        ObjectMapper objectMapper
    ) {
        this.accountRepository = accountRepository;
        this.journalEntryRepository = journalEntryRepository;
        this.journalLineRepository = journalLineRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public UUID postJournal(String reference, String description, List<PostingLeg> legs) {
        if (legs == null || legs.size() < 2) {
            throw new IllegalArgumentException("Journal must contain at least two legs");
        }
        if (journalEntryRepository.existsByReference(reference)) {
            throw new IllegalStateException("Duplicate journal reference: " + reference);
        }

        long debitSum = 0;
        long creditSum = 0;
        for (PostingLeg leg : legs) {
            if (leg.amountMinor() <= 0) {
                throw new IllegalArgumentException("Leg amount must be positive");
            }
            if ("DEBIT".equals(leg.direction())) {
                debitSum += leg.amountMinor();
            } else if ("CREDIT".equals(leg.direction())) {
                creditSum += leg.amountMinor();
            } else {
                throw new IllegalArgumentException("Invalid direction: " + leg.direction());
            }
        }
        if (debitSum != creditSum) {
            throw new IllegalArgumentException(
                "Unbalanced journal: debits=" + debitSum + " credits=" + creditSum
            );
        }

        List<UUID> orderedAccountIds = legs.stream()
            .map(PostingLeg::accountId)
            .distinct()
            .sorted()
            .toList();

        List<Account> lockedAccounts = accountRepository.findAllByIdForUpdateOrdered(orderedAccountIds);
        if (lockedAccounts.size() != orderedAccountIds.size()) {
            throw new IllegalArgumentException("One or more accounts do not exist");
        }

        Map<UUID, Account> accountMap = new HashMap<>();
        for (Account account : lockedAccounts) {
            if (!"ACTIVE".equals(account.getStatus())) {
                throw new IllegalStateException("Account not ACTIVE: " + account.getAccountNumber());
            }
            accountMap.put(account.getId(), account);
        }

        UUID journalId = UUID.randomUUID();
        JournalEntry entry = new JournalEntry(journalId, reference, description, "POSTED");
        journalEntryRepository.save(entry);

        for (PostingLeg leg : legs) {
            Account account = accountMap.get(leg.accountId());
            if (!account.getCurrency().equals(leg.currency())) {
                throw new IllegalArgumentException("Currency mismatch on account " + account.getAccountNumber());
            }

            long delta = switch (account.getAccountType()) {
                case "ASSET", "EXPENSE" -> "DEBIT".equals(leg.direction()) ? leg.amountMinor() : -leg.amountMinor();
                case "LIABILITY", "EQUITY", "REVENUE" -> "CREDIT".equals(leg.direction()) ? leg.amountMinor() : -leg.amountMinor();
                default -> throw new IllegalStateException("Unsupported account type: " + account.getAccountType());
            };

            account.applyDelta(delta);
            journalLineRepository.save(new JournalLine(
                UUID.randomUUID(),
                journalId,
                account.getId(),
                leg.direction(),
                leg.amountMinor(),
                leg.currency()
            ));
        }

        OutboxEvent outbox = new OutboxEvent(
            UUID.randomUUID(),
            "JOURNAL_ENTRY",
            journalId,
            "JOURNAL_POSTED",
            toJson(Map.of(
                "journalId", journalId.toString(),
                "reference", reference,
                "totalAmountMinor", debitSum
            ))
        );
        outboxEventRepository.save(outbox);

        return journalId;
    }

    private String toJson(Map<String, Object> payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize outbox payload", e);
        }
    }
}
