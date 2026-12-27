package com.dinasaleh.orders.events;

import java.math.BigDecimal;

/** Carries the amount, so that payment-service does not have to ask order-service for it. */
public record StockReserved(BigDecimal totalAmount) {
}
