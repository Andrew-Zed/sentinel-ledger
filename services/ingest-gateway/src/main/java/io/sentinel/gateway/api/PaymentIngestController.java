package io.sentinel.gateway.api;

import io.sentinel.gateway.service.IdempotencyService;
import io.sentinel.gateway.service.IdempotencyService.ReservationResult;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestClientException;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentIngestController {

    private final IdempotencyService idempotencyService;
    private final RestClient ledgerCoreClient;

    public PaymentIngestController(
        IdempotencyService idempotencyService,
        RestClient ledgerCoreClient
    ) {
        this.idempotencyService = idempotencyService;
        this.ledgerCoreClient = ledgerCoreClient;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> submitPayment(
        @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
        @RequestHeader(name = "X-Client-Id", required = false) String clientId,
        @RequestBody String rawPayload
    ) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return ResponseEntity.badRequest().body("{\"error\":\"Idempotency-Key header is required\"}");
        }
        if (clientId == null || clientId.isBlank()) {
            return ResponseEntity.badRequest().body("{\"error\":\"X-Client-Id header is required\"}");
        }
        clientId = clientId.trim();

        String requestHash = idempotencyService.hashPayload(rawPayload);
        ReservationResult reservation = idempotencyService.reserve(clientId, idempotencyKey, requestHash);

        return switch (reservation.state()) {
            case PAYLOAD_MISMATCH -> ResponseEntity.status(HttpStatus.CONFLICT)
                .body("{\"error\":\"Idempotency-Key reused with different request payload\"}");
            case IN_PROGRESS -> ResponseEntity.status(HttpStatus.CONFLICT)
                .body("{\"error\":\"Request with this Idempotency-Key is already in progress\"}");
            case REPLAY -> ResponseEntity.status(reservation.status())
                .contentType(MediaType.APPLICATION_JSON)
                .body(reservation.body());
            case ACQUIRED -> forwardToLedger(clientId, idempotencyKey, rawPayload);
        };
    }

    private ResponseEntity<String> forwardToLedger(String clientId, String key, String rawPayload) {
        try {
            ResponseEntity<String> response = ledgerCoreClient.post()
                .uri("/api/v1/journals")
                .contentType(MediaType.APPLICATION_JSON)
                .body(rawPayload)
                .retrieve()
                .toEntity(String.class);

            int status = response.getStatusCode().value();
            String body = response.getBody() == null ? "{}" : response.getBody();
            idempotencyService.complete(clientId, key, status, body);

            return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body);
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            String body = ex.getResponseBodyAsString();
            idempotencyService.fail(clientId, key, status, body);

            return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body);
        } catch (RestClientException ex) {
            int status = HttpStatus.SERVICE_UNAVAILABLE.value();
            String body = "{\"error\":\"Ledger core unavailable\"}";
            idempotencyService.fail(clientId, key, status, body);
            return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body);
        }
    }
}
