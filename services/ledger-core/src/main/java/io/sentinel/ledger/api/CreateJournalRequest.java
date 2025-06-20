package io.sentinel.ledger.api;

import java.util.List;

public record CreateJournalRequest(
    String reference,
    String description,
    List<PostingLegRequest> legs
) {}
