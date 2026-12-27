package com.dinasaleh.orders.inventory.outbox;

import java.time.Instant;
import java.util.UUID;

import com.dinasaleh.orders.events.EventEnvelope;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

@Component
public class OutboxRecorder {

    private final OutboxEventRepository events;
    private final JsonMapper jsonMapper;

    public OutboxRecorder(OutboxEventRepository events, JsonMapper jsonMapper) {
        this.events = events;
        this.jsonMapper = jsonMapper;
    }

    /** MANDATORY: an event must only be saved inside the transaction that changes the data. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String eventType, UUID orderId, String correlationId, Object payload) {
        UUID eventId = UUID.randomUUID();
        Instant now = Instant.now();
        EventEnvelope<Object> envelope =
                new EventEnvelope<>(eventId, eventType, orderId, correlationId, now, payload);
        events.save(new OutboxEvent(eventId, orderId, eventType, jsonMapper.writeValueAsString(envelope), now));
    }
}
