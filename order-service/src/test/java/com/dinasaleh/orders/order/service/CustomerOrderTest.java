package com.dinasaleh.orders.order.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

class CustomerOrderTest {

    @Test
    void startsPendingAndAddsUpItsLines() {
        CustomerOrder order = newOrder();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(order.getTotalAmount()).isEqualByComparingTo("8500.00");
    }

    @Test
    void staysConfirmed() {
        CustomerOrder order = newOrder();

        assertThat(order.confirm()).isTrue();
        assertThat(order.cancel("too late")).isFalse();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(order.getCancellationReason()).isNull();
    }

    @Test
    void staysCancelledWithItsFirstReason() {
        CustomerOrder order = newOrder();

        assertThat(order.cancel("declined")).isTrue();
        assertThat(order.cancel("another reason")).isFalse();
        assertThat(order.confirm()).isFalse();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getCancellationReason()).isEqualTo("declined");
    }

    private CustomerOrder newOrder() {
        return CustomerOrder.pending("customer-1", List.of(
                new OrderLine("LAPTOP-001", 1, new BigDecimal("8000.00")),
                new OrderLine("MOUSE-001", 2, new BigDecimal("250.00"))), "test");
    }
}
