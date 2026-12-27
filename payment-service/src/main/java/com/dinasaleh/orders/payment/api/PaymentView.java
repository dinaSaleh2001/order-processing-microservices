package com.dinasaleh.orders.payment.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.dinasaleh.orders.payment.service.Payment;
import com.dinasaleh.orders.payment.service.PaymentStatus;

public record PaymentView(
        UUID id,
        UUID orderId,
        BigDecimal amount,
        PaymentStatus status,
        String failureReason,
        Instant createdAt) {

    static PaymentView of(Payment payment) {
        return new PaymentView(payment.getId(), payment.getOrderId(), payment.getAmount(), payment.getStatus(),
                payment.getFailureReason(), payment.getCreatedAt());
    }
}
