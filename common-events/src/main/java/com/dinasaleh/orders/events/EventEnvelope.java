package com.dinasaleh.orders.events;

import java.time.Instant;
import java.util.UUID;

/**
 * The wrapper of every event. A service saves the JSON of the whole envelope in its outbox and
 * publishes it as a plain String. A consumer reads eventType first and then parses the String
 * into the envelope with the matching payload record. The messages carry no Java class names,
 * so the services are not tied to each other's classes.
 */
public record EventEnvelope<T>(
        UUID eventId,
        String eventType,
        UUID orderId,
        String correlationId,
        Instant occurredAt,
        T payload) {
}
