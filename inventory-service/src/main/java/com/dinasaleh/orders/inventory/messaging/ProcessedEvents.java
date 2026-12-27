package com.dinasaleh.orders.inventory.messaging;

import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Remembers the events already handled, because Kafka can deliver an event more than once. */
@Component
public class ProcessedEvents {

    private final JdbcClient jdbcClient;

    public ProcessedEvents(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /**
     * The insert itself decides, not an earlier read: of two transactions with the same event ID,
     * the second waits for the first and then inserts nothing.
     *
     * @return false if the event was handled before
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean markProcessed(UUID eventId) {
        return jdbcClient.sql("""
                INSERT INTO processed_events (event_id, processed_at)
                VALUES (:eventId, now())
                ON CONFLICT DO NOTHING
                """)
                .param("eventId", eventId)
                .update() == 1;
    }
}
