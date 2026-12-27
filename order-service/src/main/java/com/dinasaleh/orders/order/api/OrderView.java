package com.dinasaleh.orders.order.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.dinasaleh.orders.order.service.CustomerOrder;
import com.dinasaleh.orders.order.service.OrderLine;
import com.dinasaleh.orders.order.service.OrderStatus;

public record OrderView(
        UUID id,
        String customerId,
        OrderStatus status,
        String cancellationReason,
        BigDecimal totalAmount,
        List<OrderLine> items,
        Instant createdAt,
        Instant updatedAt) {

    static OrderView of(CustomerOrder order) {
        return new OrderView(order.getId(), order.getCustomerId(), order.getStatus(),
                order.getCancellationReason(), order.getTotalAmount(), List.copyOf(order.getLines()),
                order.getCreatedAt(), order.getUpdatedAt());
    }
}
