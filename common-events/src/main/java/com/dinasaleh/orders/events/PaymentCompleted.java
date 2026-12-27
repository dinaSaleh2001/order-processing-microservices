package com.dinasaleh.orders.events;

import java.math.BigDecimal;
import java.util.UUID;

public record PaymentCompleted(UUID paymentId, BigDecimal amount) {
}
