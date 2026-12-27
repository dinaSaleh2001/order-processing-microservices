package com.dinasaleh.orders.order.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import com.dinasaleh.orders.events.EventTypes;
import com.dinasaleh.orders.events.OrderCreated;
import com.dinasaleh.orders.events.OrderItem;
import com.dinasaleh.orders.order.messaging.ProcessedEvents;
import com.dinasaleh.orders.order.outbox.OutboxRecorder;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final OrderRepository orders;
    private final ProductRepository products;
    private final ProcessedEvents processedEvents;
    private final OutboxRecorder outboxRecorder;

    public OrderService(OrderRepository orders, ProductRepository products, ProcessedEvents processedEvents,
            OutboxRecorder outboxRecorder) {
        this.orders = orders;
        this.products = products;
        this.processedEvents = processedEvents;
        this.outboxRecorder = outboxRecorder;
    }

    /** Saves the order and its OrderCreated event together: both or neither. */
    @Transactional
    public CustomerOrder create(String customerId, List<OrderItem> items, String correlationId) {
        CustomerOrder order = orders.save(CustomerOrder.pending(customerId, price(items), correlationId));
        outboxRecorder.record(EventTypes.ORDER_CREATED, order.getId(), correlationId,
                new OrderCreated(customerId, items, order.getTotalAmount()));
        log.info("Order {} created, total {}", order.getId(), order.getTotalAmount());
        return order;
    }

    @Transactional(readOnly = true)
    public CustomerOrder get(UUID id) {
        return orders.findById(id).orElseThrow(() -> new OrderNotFoundException(id));
    }

    @Transactional
    public void confirm(UUID eventId, UUID orderId) {
        if (!processedEvents.markProcessed(eventId)) {
            return;
        }
        if (lock(orderId).confirm()) {
            log.info("Order {} confirmed", orderId);
        }
    }

    @Transactional
    public void cancel(UUID eventId, UUID orderId, String reason) {
        if (!processedEvents.markProcessed(eventId)) {
            return;
        }
        if (lock(orderId).cancel(reason)) {
            log.info("Order {} cancelled: {}", orderId, reason);
        }
    }

    private CustomerOrder lock(UUID orderId) {
        return orders.findForUpdate(orderId).orElseThrow(() -> new OrderNotFoundException(orderId));
    }

    // Prices come from our own list, never from the client
    private List<OrderLine> price(List<OrderItem> items) {
        List<String> skus = items.stream().map(OrderItem::sku).toList();
        if (skus.stream().distinct().count() != skus.size()) {
            throw new InvalidOrderException("Each product may appear only once in an order");
        }
        Map<String, Product> known = products.findAllById(skus).stream()
                .collect(Collectors.toMap(Product::getSku, Function.identity()));
        skus.stream().filter(Predicate.not(known::containsKey)).findFirst().ifPresent(sku -> {
            throw new InvalidOrderException("Unknown product: " + sku);
        });
        return items.stream()
                .map(item -> new OrderLine(item.sku(), item.quantity(), known.get(item.sku()).getPrice()))
                .toList();
    }
}
