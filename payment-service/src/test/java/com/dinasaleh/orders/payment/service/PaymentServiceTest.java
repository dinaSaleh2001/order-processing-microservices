package com.dinasaleh.orders.payment.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.dinasaleh.orders.events.EventEnvelope;
import com.dinasaleh.orders.events.EventTypes;
import com.dinasaleh.orders.events.StockReserved;
import com.dinasaleh.orders.payment.provider.PaymentProvider;
import com.dinasaleh.orders.payment.provider.ProviderResult;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentStore store;

    @Mock
    private PaymentProvider provider;

    @InjectMocks
    private PaymentService service;

    private final UUID orderId = UUID.randomUUID();
    private final EventEnvelope<StockReserved> event = new EventEnvelope<>(UUID.randomUUID(),
            EventTypes.STOCK_RESERVED, orderId, "test", Instant.now(),
            new StockReserved(new BigDecimal("500.00")));

    @Test
    void chargesWithTheOrderIdAsReferenceAndSavesTheResult() {
        when(store.findByOrderId(orderId)).thenReturn(Optional.empty());
        when(provider.charge(orderId, new BigDecimal("500.00"))).thenReturn(ProviderResult.success());

        service.pay(event);

        verify(store).save(event, ProviderResult.success());
    }

    @Test
    void doesNotChargeAnOrderThatHasAPayment() {
        when(store.findByOrderId(any())).thenReturn(Optional.of(
                new Payment(orderId, new BigDecimal("500.00"), ProviderResult.success())));

        service.pay(event);

        verifyNoInteractions(provider);
    }
}
