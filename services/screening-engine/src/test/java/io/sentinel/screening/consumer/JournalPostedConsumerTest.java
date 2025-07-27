package io.sentinel.screening.consumer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.sentinel.screening.service.ScreeningDecisionService;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.Acknowledgment;

@ExtendWith(MockitoExtension.class)
class JournalPostedConsumerTest {

    @Mock
    KafkaTemplate<String, String> kafkaTemplate;

    @Mock
    StringRedisTemplate redisTemplate;

    @Mock
    ValueOperations<String, String> valueOperations;

    @Mock
    Acknowledgment acknowledgment;

    JournalPostedConsumer consumer;
    ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        consumer = new JournalPostedConsumer(
            objectMapper,
            kafkaTemplate,
            redisTemplate,
            new ScreeningDecisionService(),
            "sentinel.screening.decisions",
            "sentinel.screening.dlq",
            100_000_000L
        );
    }

    @Test
    void publishesApprovedDecisionAndAcknowledges() throws Exception {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(anyString(), eq("1"), any(Duration.class))).thenReturn(true);
        when(kafkaTemplate.send(anyString(), anyString(), anyString()))
            .thenReturn(CompletableFuture.completedFuture(null));

        consumer.onJournalPosted(
            "{\"journalId\":\"journal-1\",\"totalAmountMinor\":50000}",
            acknowledgment
        );

        verify(kafkaTemplate).send(
            eq("sentinel.screening.decisions"),
            eq("journal-1"),
            org.mockito.ArgumentMatchers.contains("\"decision\":\"APPROVED\"")
        );
        verify(acknowledgment).acknowledge();
    }

    @Test
    void skipsDuplicateJournalAndAcknowledges() throws Exception {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(anyString(), eq("1"), any(Duration.class))).thenReturn(false);

        consumer.onJournalPosted(
            "{\"journalId\":\"journal-2\",\"totalAmountMinor\":50000}",
            acknowledgment
        );

        verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());
        verify(acknowledgment).acknowledge();
    }

    @Test
    void sendsMalformedEventToDlqAndAcknowledges() throws Exception {
        when(kafkaTemplate.send(anyString(),  eq((String)null), anyString()))
            .thenReturn(CompletableFuture.completedFuture(null));

        consumer.onJournalPosted("{\"reference\":\"missing-fields\"}", acknowledgment);

        verify(kafkaTemplate).send(
            eq("sentinel.screening.dlq"),
            eq((String) null),
            org.mockito.ArgumentMatchers.contains("\"error\"")
        );
        verify(acknowledgment).acknowledge();
    }
}
