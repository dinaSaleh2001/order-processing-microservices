package com.dinasaleh.orders.inventory.messaging;

import com.dinasaleh.orders.events.EventEnvelope;
import com.dinasaleh.orders.events.EventTypes;
import com.dinasaleh.orders.events.OrderCreated;
import com.dinasaleh.orders.events.PaymentCompleted;
import com.dinasaleh.orders.events.PaymentFailed;
import com.dinasaleh.orders.events.Topics;
import com.dinasaleh.orders.inventory.config.CorrelationIdFilter;
import com.dinasaleh.orders.inventory.service.InventoryService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reserves stock for new orders, and commits or releases it when the payment result arrives. */
@Component
public class InventoryEventsListener {

    private static final Logger log = LoggerFactory.getLogger(InventoryEventsListener.class);

    private final InventoryService inventoryService;
    private final JsonMapper jsonMapper;

    public InventoryEventsListener(InventoryService inventoryService, JsonMapper jsonMapper) {
        this.inventoryService = inventoryService;
        this.jsonMapper = jsonMapper;
    }

    @KafkaListener(topics = {Topics.ORDER_EVENTS, Topics.PAYMENT_EVENTS})
    public void onEvent(String message) {
        JsonNode json = jsonMapper.readTree(message);
        String eventType = json.path("eventType").asString("");
        String correlationId = json.path("correlationId").asString("");

        try (MDC.MDCCloseable ignored = MDC.putCloseable(CorrelationIdFilter.MDC_KEY, correlationId)) {
            switch (eventType) {
                case EventTypes.ORDER_CREATED -> {
                    EventEnvelope<OrderCreated> event =
                            jsonMapper.readValue(message, new TypeReference<>() { });
                    inventoryService.reserve(event);
                }
                case EventTypes.PAYMENT_COMPLETED -> {
                    EventEnvelope<PaymentCompleted> event =
                            jsonMapper.readValue(message, new TypeReference<>() { });
                    inventoryService.commit(event.eventId(), event.orderId());
                }
                case EventTypes.PAYMENT_FAILED -> {
                    EventEnvelope<PaymentFailed> event =
                            jsonMapper.readValue(message, new TypeReference<>() { });
                    inventoryService.release(event.eventId(), event.orderId(), event.correlationId());
                }
                default -> log.debug("Ignoring event of type {}", eventType);
            }
        }
    }
}
