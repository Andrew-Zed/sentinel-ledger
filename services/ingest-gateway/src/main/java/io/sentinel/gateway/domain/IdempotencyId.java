package io.sentinel.gateway.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

@Embeddable
public class IdempotencyId implements Serializable {

    @Column(name = "client_id", nullable = false, length = 64)
    private String clientId;

    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;

    protected IdempotencyId() {}

    public IdempotencyId(String clientId, String idempotencyKey) {
        this.clientId = clientId;
        this.idempotencyKey = idempotencyKey;
    }

    public String clientId() { return clientId; }
    public String idempotencyKey() { return idempotencyKey; }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (!(obj instanceof IdempotencyId that)) return false;
        return Objects.equals(clientId, that.clientId)
            && Objects.equals(idempotencyKey, that.idempotencyKey);
    }

    @Override
    public int hashCode() {
        return Objects.hash(clientId, idempotencyKey);
    }
}
