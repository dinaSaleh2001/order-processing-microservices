package com.dinasaleh.orders.events;

import java.math.BigDecimal;
import java.util.List;

public record OrderCreated(String customerId, List<OrderItem> items, BigDecimal totalAmount) {
}
