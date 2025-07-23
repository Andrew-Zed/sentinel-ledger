package io.sentinel.screening.consumer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

@Component
public class JournalPostedConsumer {

    private static final Logger log = LoggerFactory.getLogger(JournalPostedConsumer.class);

    private final ObjectMapper objectMapper;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final String decisionTopic;
    private final long highValueThresholdMinor;
    private final Set<String> processedEventKeys = ConcurrentHashMap.newKeySet();

    public JournalPostedConsumer(
        ObjectMapper objectMapper,
        KafkaTemplate<String, String> kafkaTemplate,
        @Value("${sentinel.screening.output-topic:sentinel.screening.decisions}") String decisionTopic,
        @Value("${sentinel.screening.high-value-threshold-minor:100000000}") long highValueThresholdMinor
    ) {
        this.objectMapper = objectMapper;
        this.kafkaTemplate = kafkaTemplate;
        this.decisionTopic = decisionTopic;
        this.highValueThresholdMinor = highValueThresholdMinor;
    }

    @KafkaListener(topics = "${sentinel.screening.input-topic:sentinel.ledger.journal-posted}")
    public void onJournalPosted(String payload, Acknowledgment ack) throws Exception {
        JsonNode root = objectMapper.readTree(payload);
        String journalId = root.path("journalId").asText("");
        long totalMinor = root.path("totalAmountMinor").asLong(0L);

        if (!journalId.isBlank() && !processedEventKeys.add(journalId)) {
            log.info("Skipping duplicate journal screening event journalId={}", journalId);
            ack.acknowledge();
            return;
        }

        String decision = totalMinor >= highValueThresholdMinor ? "REVIEW_REQUIRED" : "APPROVED";
        String decisionEvent = objectMapper.writeValueAsString(
            Map.of(
                "journalId", journalId,
                "decision", decision,
                "totalAmountMinor", totalMinor
            )
        );

        kafkaTemplate.send(decisionTopic, journalId, decisionEvent);
        log.info("Screened journalId={} decision={} totalAmountMinor={}", journalId, decision, totalMinor);
        ack.acknowledge();
    }
}
