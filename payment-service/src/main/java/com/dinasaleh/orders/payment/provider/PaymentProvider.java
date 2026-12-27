package com.dinasaleh.orders.payment.provider;

import java.math.BigDecimal;
import java.util.UUID;

public interface PaymentProvider {

    /**
     * Takes the money. A call repeated with the same reference must return the first result
     * and must not charge again.
     */
    ProviderResult charge(UUID idempotencyReference, BigDecimal amount);
}
