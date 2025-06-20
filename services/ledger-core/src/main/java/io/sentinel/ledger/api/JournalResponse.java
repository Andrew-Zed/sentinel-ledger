package io.sentinel.ledger.api;

import java.util.UUID;

public record JournalResponse(
    UUID journalId,
    String reference,
    String status
) {}
