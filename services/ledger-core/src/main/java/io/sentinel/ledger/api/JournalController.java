package io.sentinel.ledger.api;

import io.sentinel.ledger.service.LedgerPostingService;
import io.sentinel.ledger.service.PostingLeg;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/journals")
public class JournalController {

    private final LedgerPostingService postingService;

    public JournalController(LedgerPostingService postingService) {
        this.postingService = postingService;
    }

    @PostMapping
    public ResponseEntity<JournalResponse> postJournal(@RequestBody CreateJournalRequest request) {
        List<PostingLeg> legs = request.legs().stream()
            .map(leg -> new PostingLeg(leg.accountId(), leg.direction(), leg.amountMinor(), leg.currency()))
            .toList();

        UUID journalId = postingService.postJournal(request.reference(), request.description(), legs);
        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(new JournalResponse(journalId, request.reference(), "POSTED"));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleBadRequest(IllegalArgumentException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", ex.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> handleConflict(IllegalStateException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", ex.getMessage()));
    }
}
