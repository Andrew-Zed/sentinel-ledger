package io.sentinel.ledger.service;

import java.util.UUID;

public record PostingLeg(
    UUID accountId,
    String direction, // DEBIT or CREDIT
    long amountMinor,
    String currency
) {}
