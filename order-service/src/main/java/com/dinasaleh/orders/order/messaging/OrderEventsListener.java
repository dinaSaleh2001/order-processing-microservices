package com.dinasaleh.orders.order.messaging;

import com.dinasaleh.orders.events.EventEnvelope;
import com.dinasaleh.orders.events.EventTypes;
import com.dinasaleh.orders.events.PaymentCompleted;
import com.dinasaleh.orders.events.PaymentFailed;
import com.dinasaleh.orders.events.StockRejected;
import com.dinasaleh.orders.events.Topics;
import com.dinasaleh.orders.order.config.CorrelationIdFilter;
import com.dinasaleh.orders.order.service.OrderService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Applies the results of inventory-service and payment-service to the order. */
@Component
public class OrderEventsListener {

    private static final Logger log = LoggerFactory.getLogger(OrderEventsListener.class);

    private final OrderService orderService;
    private final JsonMapper jsonMapper;

    public OrderEventsListener(OrderService orderService, JsonMapper jsonMapper) {
        this.orderService = orderService;
        this.jsonMapper = jsonMapper;
    }

    @KafkaListener(topics = {Topics.INVENTORY_EVENTS, Topics.PAYMENT_EVENTS})
    public void onEvent(String message) {
        JsonNode json = jsonMapper.readTree(message);
        String eventType = json.path("eventType").asString("");
        String correlationId = json.path("correlationId").asString("");

        try (MDC.MDCCloseable ignored = MDC.putCloseable(CorrelationIdFilter.MDC_KEY, correlationId)) {
            switch (eventType) {
                case EventTypes.PAYMENT_COMPLETED -> {
                    EventEnvelope<PaymentCompleted> event =
                            jsonMapper.readValue(message, new TypeReference<>() { });
                    orderService.confirm(event.eventId(), event.orderId());
                }
                case EventTypes.PAYMENT_FAILED -> {
                    EventEnvelope<PaymentFailed> event =
                            jsonMapper.readValue(message, new TypeReference<>() { });
                    orderService.cancel(event.eventId(), event.orderId(), event.payload().reason());
                }
                case EventTypes.STOCK_REJECTED -> {
                    EventEnvelope<StockRejected> event =
                            jsonMapper.readValue(message, new TypeReference<>() { });
                    orderService.cancel(event.eventId(), event.orderId(), event.payload().reason());
                }
                default -> log.debug("Ignoring event of type {}", eventType);
            }
        }
    }
}
