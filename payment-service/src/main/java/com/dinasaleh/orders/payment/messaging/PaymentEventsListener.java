package com.dinasaleh.orders.payment.messaging;

import com.dinasaleh.orders.events.EventEnvelope;
import com.dinasaleh.orders.events.EventTypes;
import com.dinasaleh.orders.events.StockReserved;
import com.dinasaleh.orders.events.Topics;
import com.dinasaleh.orders.payment.config.CorrelationIdFilter;
import com.dinasaleh.orders.payment.service.PaymentService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Takes the payment once the stock of an order is reserved. */
@Component
public class PaymentEventsListener {

    private static final Logger log = LoggerFactory.getLogger(PaymentEventsListener.class);

    private final PaymentService paymentService;
    private final JsonMapper jsonMapper;

    public PaymentEventsListener(PaymentService paymentService, JsonMapper jsonMapper) {
        this.paymentService = paymentService;
        this.jsonMapper = jsonMapper;
    }

    @KafkaListener(topics = Topics.INVENTORY_EVENTS)
    public void onEvent(String message) {
        JsonNode json = jsonMapper.readTree(message);
        String eventType = json.path("eventType").asString("");
        String correlationId = json.path("correlationId").asString("");

        try (MDC.MDCCloseable ignored = MDC.putCloseable(CorrelationIdFilter.MDC_KEY, correlationId)) {
            if (EventTypes.STOCK_RESERVED.equals(eventType)) {
                EventEnvelope<StockReserved> event = jsonMapper.readValue(message, new TypeReference<>() { });
                paymentService.pay(event);
            } else {
                log.debug("Ignoring event of type {}", eventType);
            }
        }
    }
}
