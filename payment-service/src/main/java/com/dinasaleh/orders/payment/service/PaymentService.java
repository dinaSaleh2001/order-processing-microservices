package com.dinasaleh.orders.payment.service;

import com.dinasaleh.orders.events.EventEnvelope;
import com.dinasaleh.orders.events.StockReserved;
import com.dinasaleh.orders.payment.provider.PaymentProvider;
import com.dinasaleh.orders.payment.provider.ProviderResult;

import org.springframework.stereotype.Service;

/**
 * Deliberately not transactional: a call to a real payment provider can be slow or fail, and no
 * database transaction may stay open while waiting for it. The transactions are in
 * {@link PaymentStore}.
 */
@Service
public class PaymentService {

    private final PaymentStore store;
    private final PaymentProvider provider;

    public PaymentService(PaymentStore store, PaymentProvider provider) {
        this.store = store;
        this.provider = provider;
    }

    public void pay(EventEnvelope<StockReserved> event) {
        // Only saves work. If the service stops after the charge and before the save, the event
        // comes again and the order ID as reference stops the provider from charging twice.
        if (store.findByOrderId(event.orderId()).isPresent()) {
            return;
        }
        ProviderResult result = provider.charge(event.orderId(), event.payload().totalAmount());
        store.save(event, result);
    }
}
