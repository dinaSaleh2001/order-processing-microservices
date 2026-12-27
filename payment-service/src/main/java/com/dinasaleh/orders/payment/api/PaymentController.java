package com.dinasaleh.orders.payment.api;

import java.util.UUID;

import com.dinasaleh.orders.payment.service.PaymentStore;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    private final PaymentStore store;

    public PaymentController(PaymentStore store) {
        this.store = store;
    }

    @GetMapping("/{orderId}")
    public PaymentView get(@PathVariable UUID orderId) {
        return store.findByOrderId(orderId)
                .map(PaymentView::of)
                .orElseThrow(() -> new PaymentNotFoundException(orderId));
    }
}
