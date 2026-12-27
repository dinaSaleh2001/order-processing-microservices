package com.dinasaleh.orders.payment.provider;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Stands in for a real provider. It moves no money, and the same amount always gives the same
 * answer, so a repeated call is harmless.
 */
@Component
public class SimulatedPaymentProvider implements PaymentProvider {

    private final BigDecimal limit;

    public SimulatedPaymentProvider(@Value("${app.payment.limit}") BigDecimal limit) {
        this.limit = limit;
    }

    @Override
    public ProviderResult charge(UUID idempotencyReference, BigDecimal amount) {
        if (amount.compareTo(limit) > 0) {
            return ProviderResult.declined("Payment declined: amount is above the limit");
        }
        return ProviderResult.success();
    }
}
