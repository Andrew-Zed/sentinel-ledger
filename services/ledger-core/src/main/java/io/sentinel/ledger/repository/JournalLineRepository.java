package io.sentinel.ledger.repository;

import io.sentinel.ledger.domain.JournalLine;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JournalLineRepository extends JpaRepository<JournalLine, UUID> {
}
