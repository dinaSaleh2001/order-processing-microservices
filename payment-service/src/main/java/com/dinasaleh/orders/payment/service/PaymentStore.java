package com.dinasaleh.orders.payment.service;

import java.util.Optional;
import java.util.UUID;

import com.dinasaleh.orders.events.EventEnvelope;
import com.dinasaleh.orders.events.EventTypes;
import com.dinasaleh.orders.events.PaymentCompleted;
import com.dinasaleh.orders.events.PaymentFailed;
import com.dinasaleh.orders.events.StockReserved;
import com.dinasaleh.orders.payment.messaging.ProcessedEvents;
import com.dinasaleh.orders.payment.outbox.OutboxRecorder;
import com.dinasaleh.orders.payment.provider.ProviderResult;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The database transactions of a payment. They live in their own bean because
 * {@code @Transactional} works through a proxy: a call from one method to another inside
 * the same class would not start a transaction.
 */
@Component
public class PaymentStore {

    private static final Logger log = LoggerFactory.getLogger(PaymentStore.class);

    private final PaymentRepository payments;
    private final ProcessedEvents processedEvents;
    private final OutboxRecorder outboxRecorder;

    public PaymentStore(PaymentRepository payments, ProcessedEvents processedEvents, OutboxRecorder outboxRecorder) {
        this.payments = payments;
        this.processedEvents = processedEvents;
        this.outboxRecorder = outboxRecorder;
    }

    @Transactional(readOnly = true)
    public Optional<Payment> findByOrderId(UUID orderId) {
        return payments.findByOrderId(orderId);
    }

    /** Saves the payment, the handled event ID and the result event together. */
    @Transactional
    public void save(EventEnvelope<StockReserved> event, ProviderResult result) {
        if (!processedEvents.markProcessed(event.eventId())) {
            return;
        }
        Payment payment = payments.save(
                new Payment(event.orderId(), event.payload().totalAmount(), result));
        if (result.approved()) {
            outboxRecorder.record(EventTypes.PAYMENT_COMPLETED, event.orderId(), event.correlationId(),
                    new PaymentCompleted(payment.getId(), payment.getAmount()));
        } else {
            outboxRecorder.record(EventTypes.PAYMENT_FAILED, event.orderId(), event.correlationId(),
                    new PaymentFailed(result.declineReason()));
        }
        log.info("Payment for order {} is {}", event.orderId(), payment.getStatus());
    }
}
