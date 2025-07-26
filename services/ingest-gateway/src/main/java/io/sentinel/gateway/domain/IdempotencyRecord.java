package io.sentinel.gateway.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "idempotency_keys")
public class IdempotencyRecord {

    @EmbeddedId
    private IdempotencyId id;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "status", nullable = false, length = 20)
    private String status; // IN_PROGRESS, COMPLETED, FAILED

    @Column(name = "response_status")
    private Integer responseStatus;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_body", columnDefinition = "jsonb")
    private String responseBody;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected IdempotencyRecord() {}

    public IdempotencyRecord(String clientId, String idempotencyKey, String requestHash) {
        this.id = new IdempotencyId(clientId, idempotencyKey);
        this.requestHash = requestHash;
        this.status = "IN_PROGRESS";
        this.createdAt = OffsetDateTime.now();
        this.updatedAt = OffsetDateTime.now();
    }

    public void markCompleted(int responseStatus, String responseBody) {
        this.status = "COMPLETED";
        this.responseStatus = responseStatus;
        this.responseBody = responseBody;
        this.updatedAt = OffsetDateTime.now();
    }

    public void markFailed(int responseStatus, String responseBody) {
        this.status = "FAILED";
        this.responseStatus = responseStatus;
        this.responseBody = responseBody;
        this.updatedAt = OffsetDateTime.now();
    }

    public IdempotencyId getId() { return id; }
    public String getRequestHash() { return requestHash; }
    public String getStatus() { return status; }
    public Integer getResponseStatus() { return responseStatus; }
    public String getResponseBody() { return responseBody; }
}
