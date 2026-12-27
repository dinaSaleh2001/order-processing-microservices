package com.dinasaleh.orders.payment.api;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import com.dinasaleh.orders.payment.provider.ProviderResult;
import com.dinasaleh.orders.payment.service.Payment;
import com.dinasaleh.orders.payment.service.PaymentStore;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(PaymentController.class)
class PaymentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PaymentStore store;

    @Test
    void returnsThePaymentOfAnOrder() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(store.findByOrderId(orderId)).thenReturn(Optional.of(
                new Payment(orderId, new BigDecimal("500.00"), ProviderResult.success())));

        mockMvc.perform(get("/api/v1/payments/" + orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void answers404WhenThereIsNoPayment() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(store.findByOrderId(orderId)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/payments/" + orderId)).andExpect(status().isNotFound());
    }

    @Test
    void answers400ForAnIdThatIsNotAUuid() throws Exception {
        mockMvc.perform(get("/api/v1/payments/abc")).andExpect(status().isBadRequest());
    }
}
