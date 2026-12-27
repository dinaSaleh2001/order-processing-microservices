package com.dinasaleh.orders.order.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.dinasaleh.orders.order.service.CustomerOrder;
import com.dinasaleh.orders.order.service.InvalidOrderException;
import com.dinasaleh.orders.order.service.OrderLine;
import com.dinasaleh.orders.order.service.OrderNotFoundException;
import com.dinasaleh.orders.order.service.OrderService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(OrderController.class)
class OrderControllerTest {

    private static final String MOUSE = """
            {"sku":"MOUSE-001","quantity":1}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrderService orderService;

    @Test
    void acceptsAnOrder() throws Exception {
        CustomerOrder order = CustomerOrder.pending("customer-1",
                List.of(new OrderLine("MOUSE-001", 1, new BigDecimal("250.00"))), "abc-123");
        UUID id = UUID.randomUUID();
        ReflectionTestUtils.setField(order, "id", id);
        when(orderService.create(anyString(), any(), anyString())).thenReturn(order);

        mockMvc.perform(post("/api/v1/orders")
                        .header("X-Correlation-Id", "abc-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("customer-1", MOUSE)))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", "/api/v1/orders/" + id))
                .andExpect(header().string("X-Correlation-Id", "abc-123"))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void rejectsInvalidInput() throws Exception {
        String tooMany = IntStream.range(0, 21)
                .mapToObj(i -> "{\"sku\":\"SKU-" + i + "\",\"quantity\":1}")
                .collect(Collectors.joining(","));

        create(body(" ", MOUSE)).andExpect(status().isBadRequest());
        create(body("x".repeat(65), MOUSE)).andExpect(status().isBadRequest());
        create(body("customer-1", "")).andExpect(status().isBadRequest());
        create(body("customer-1", "null")).andExpect(status().isBadRequest());
        create(body("customer-1", tooMany)).andExpect(status().isBadRequest());
        create(body("customer-1", "{\"sku\":\"MOUSE-001\",\"quantity\":0}")).andExpect(status().isBadRequest());
        create(body("customer-1", "{\"sku\":\"MOUSE-001\",\"quantity\":101}")).andExpect(status().isBadRequest());

        verifyNoInteractions(orderService);
    }

    @Test
    void answers400ForAnUnknownProduct() throws Exception {
        when(orderService.create(anyString(), any(), anyString()))
                .thenThrow(new InvalidOrderException("Unknown product: NOPE"));

        create(body("customer-1", "{\"sku\":\"NOPE\",\"quantity\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Unknown product: NOPE"));
    }

    @Test
    void answers404ForAnUnknownOrder() throws Exception {
        UUID id = UUID.randomUUID();
        when(orderService.get(id)).thenThrow(new OrderNotFoundException(id));

        mockMvc.perform(get("/api/v1/orders/" + id)).andExpect(status().isNotFound());
    }

    private ResultActions create(String body) throws Exception {
        return mockMvc.perform(post("/api/v1/orders").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String body(String customerId, String items) {
        return "{\"customerId\":\"" + customerId + "\",\"items\":[" + items + "]}";
    }
}
