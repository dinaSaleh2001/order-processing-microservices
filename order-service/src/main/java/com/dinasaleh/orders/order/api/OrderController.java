package com.dinasaleh.orders.order.api;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import com.dinasaleh.orders.events.OrderItem;
import com.dinasaleh.orders.order.config.CorrelationIdFilter;
import com.dinasaleh.orders.order.service.CustomerOrder;
import com.dinasaleh.orders.order.service.OrderService;

import org.slf4j.MDC;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    /** 202, because the order is only accepted here. Stock and payment follow through events. */
    @PostMapping
    public ResponseEntity<OrderView> create(@Valid @RequestBody CreateOrderRequest request) {
        List<OrderItem> items = request.items().stream()
                .map(item -> new OrderItem(item.sku(), item.quantity()))
                .toList();
        CustomerOrder order = orderService.create(request.customerId(), items,
                MDC.get(CorrelationIdFilter.MDC_KEY));
        return ResponseEntity.accepted()
                .location(URI.create("/api/v1/orders/" + order.getId()))
                .body(OrderView.of(order));
    }

    @GetMapping("/{id}")
    public OrderView get(@PathVariable UUID id) {
        return OrderView.of(orderService.get(id));
    }
}
