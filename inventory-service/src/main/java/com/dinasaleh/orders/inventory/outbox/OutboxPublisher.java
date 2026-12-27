package com.dinasaleh.orders.inventory.outbox;

import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.dinasaleh.orders.events.Topics;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends saved events to Kafka. Delivery is at least once: if the service stops after a send but
 * before the commit, the row is still unpublished and is sent again.
 */
@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private static final int BATCH_SIZE = 50;
    private static final long LOCK_KEY = 1L;

    private final OutboxEventRepository events;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final Duration sendTimeout;

    public OutboxPublisher(OutboxEventRepository events, KafkaTemplate<String, String> kafkaTemplate,
            @Value("${app.outbox.send-timeout}") Duration sendTimeout) {
        this.events = events;
        this.kafkaTemplate = kafkaTemplate;
        this.sendTimeout = sendTimeout;
    }

    @Transactional
    public void publishBatch() {
        // Only one instance publishes at a time. With SKIP LOCKED, two instances could send
        // a later event of an order before an earlier one.
        if (!events.tryLock(LOCK_KEY)) {
            return;
        }
        for (OutboxEvent event : events.findNextBatch(BATCH_SIZE)) {
            try {
                kafkaTemplate.send(Topics.INVENTORY_EVENTS, event.getOrderId().toString(), event.getPayload())
                        .get(sendTimeout.toMillis(), TimeUnit.MILLISECONDS);
                event.markPublished();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            } catch (ExecutionException | TimeoutException | RuntimeException ex) {
                event.recordFailedAttempt();
                log.warn("Could not publish event {} (attempt {}), will try again: {}",
                        event.getEventId(), event.getAttempts(), ex.getMessage());
                // Stop here, so that later events do not overtake this one
                return;
            }
        }
    }
}
