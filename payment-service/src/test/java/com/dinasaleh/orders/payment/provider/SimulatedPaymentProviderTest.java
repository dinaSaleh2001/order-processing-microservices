package com.dinasaleh.orders.payment.provider;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class SimulatedPaymentProviderTest {

    private final PaymentProvider provider = new SimulatedPaymentProvider(new BigDecimal("10000.00"));

    @Test
    void approvesUpToTheLimit() {
        assertThat(provider.charge(UUID.randomUUID(), new BigDecimal("10000.00")).approved()).isTrue();
    }

    @Test
    void declinesAboveTheLimit() {
        ProviderResult result = provider.charge(UUID.randomUUID(), new BigDecimal("10000.01"));

        assertThat(result.approved()).isFalse();
        assertThat(result.declineReason()).contains("limit");
    }
}
