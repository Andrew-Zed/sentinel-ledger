package io.sentinel.screening.consumer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import io.sentinel.screening.service.ScreeningDecisionService;
import java.time.Duration;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

@Component
public class JournalPostedConsumer {

    private static final Logger log = LoggerFactory.getLogger(JournalPostedConsumer.class);

    private final ObjectMapper objectMapper;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final StringRedisTemplate redisTemplate;
    private final ScreeningDecisionService decisionService;
    private final String decisionTopic;
    private final String dlqTopic;
    private final long highValueThresholdMinor;

    public JournalPostedConsumer(
        ObjectMapper objectMapper,
        KafkaTemplate<String, String> kafkaTemplate,
        StringRedisTemplate redisTemplate,
        ScreeningDecisionService decisionService,
        @Value("${sentinel.screening.output-topic:sentinel.screening.decisions}") String decisionTopic,
        @Value("${sentinel.screening.dlq-topic:sentinel.screening.dlq}") String dlqTopic,
        @Value("${sentinel.screening.high-value-threshold-minor:100000000}") long highValueThresholdMinor
    ) {
        this.objectMapper = objectMapper;
        this.kafkaTemplate = kafkaTemplate;
        this.redisTemplate = redisTemplate;
        this.decisionService = decisionService;
        this.decisionTopic = decisionTopic;
        this.dlqTopic = dlqTopic;
        this.highValueThresholdMinor = highValueThresholdMinor;
    }

    @KafkaListener(topics = "${sentinel.screening.input-topic:sentinel.ledger.journal-posted}")
    public void onJournalPosted(String payload, Acknowledgment ack) throws Exception {
        try {
            JsonNode root = objectMapper.readTree(payload);
            String journalId = root.path("journalId").asText("");
            long totalMinor = root.path("totalAmountMinor").asLong(-1L);

            if (journalId.isBlank() || totalMinor < 0) {
                throw new IllegalArgumentException("Invalid journal posted event");
            }

            Boolean firstOccurrence = redisTemplate.opsForValue()
                .setIfAbsent("sentinel:screening:processed:" + journalId, "1", Duration.ofDays(7));
            if (Boolean.FALSE.equals(firstOccurrence)) {
                log.info("Skipping duplicate journal screening event journalId={}", journalId);
                ack.acknowledge();
                return;
            }

            String decision = decisionService.decide(totalMinor, highValueThresholdMinor);
            Map<String, Object> event = decisionService.decisionEvent(journalId, totalMinor, decision);
            String decisionEvent = objectMapper.writeValueAsString(event);

            kafkaTemplate.send(decisionTopic, journalId, decisionEvent).get(5, java.util.concurrent.TimeUnit.SECONDS);
            log.info("Screened journalId={} decision={} totalAmountMinor={}", journalId, decision, totalMinor);
            ack.acknowledge();
        } catch (JsonProcessingException | IllegalArgumentException ex) {
            sendDlq(payload, ex);
            ack.acknowledge();
        } catch (Exception ex) {
            log.error("Transient screening failure; leaving Kafka offset unacknowledged", ex);
            throw ex;
        }
    }

    private void sendDlq(String payload, Exception ex) {
        try {
            String dlqEvent = objectMapper.writeValueAsString(Map.of(
                "payload", payload,
                "error", ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage()
            ));
            kafkaTemplate.send(dlqTopic, null, dlqEvent).get(5, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception dlqException) {
            log.error("Failed to publish screening DLQ event", dlqException);
        }
    }
}
