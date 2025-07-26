package io.sentinel.gateway.repository;

import io.sentinel.gateway.domain.IdempotencyRecord;
import io.sentinel.gateway.domain.IdempotencyId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IdempotencyRepository extends JpaRepository<IdempotencyRecord, IdempotencyId> {
}
