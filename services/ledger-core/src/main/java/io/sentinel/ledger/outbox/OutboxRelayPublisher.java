package io.sentinel.ledger.outbox;

import io.sentinel.ledger.domain.OutboxEvent;
import io.sentinel.ledger.repository.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;


@Component
public class OutboxRelayPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayPublisher.class);
    private final OutboxEventRepository outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final String topic;
    private final int batchSize;
    private final int maxAttempts;



    public OutboxRelayPublisher(
            OutboxEventRepository outboxRepository,
            KafkaTemplate<String, String> kafkaTemplate,
            @Value("${sentinel.kafka.topic:sentinel.ledger.journal-posted}") String topic,
            @Value("${sentinel.outbox.batch-size:50}") int batchSize,
            @Value("${sentinel.outbox.max-attempts:8}") int maxAttempts
            ) {
        this.outboxRepository = outboxRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.topic = topic;
        this.batchSize = batchSize;
        this.maxAttempts = maxAttempts;
    }

    @Transactional
    @Scheduled(fixedDelayString = "${sentinel.outbox.fixed-delay-ms:1000}")
    public void relayPendingEvents() {
        List<OutboxEvent> batch = outboxRepository.claimPendingBatch(
            batchSize,
            OffsetDateTime.now(),
            maxAttempts
        );
        for (OutboxEvent event : batch) {
            try {
                event.markInFlight();
                outboxRepository.save(event);
                kafkaTemplate.send(topic, event.getAggregateId().toString(), event.getPayload())
                        .get(5, TimeUnit.SECONDS);
                event.markPublished();
                outboxRepository.save(event);
                log.debug("Published outbox event id={} to topic={}", event.getId(), topic);
            } catch (Exception ex) {
                event.recordFailure(ex.getMessage());
                outboxRepository.save(event);
                log.warn("Failed to publish outbox event id={}", event.getId(), ex);
            }
        }

    }

}
