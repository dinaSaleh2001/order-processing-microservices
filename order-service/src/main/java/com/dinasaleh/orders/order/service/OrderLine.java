package com.dinasaleh.orders.order.service;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** One product of an order, with the price it had when the order was placed. */
@Embeddable
public record OrderLine(
        @Column(nullable = false) String sku,
        @Column(nullable = false) int quantity,
        @Column(name = "unit_price", nullable = false, precision = 19, scale = 2) BigDecimal unitPrice) {

    public BigDecimal total() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity));
    }
}
