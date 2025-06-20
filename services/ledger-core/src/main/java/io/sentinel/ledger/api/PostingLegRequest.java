package io.sentinel.ledger.api;

import java.util.UUID;

public record PostingLegRequest(
    UUID accountId,
    String direction,
    long amountMinor,
    String currency
) {}
