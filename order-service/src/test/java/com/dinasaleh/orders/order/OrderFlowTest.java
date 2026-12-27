package com.dinasaleh.orders.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.dinasaleh.orders.events.EventEnvelope;
import com.dinasaleh.orders.events.EventTypes;
import com.dinasaleh.orders.events.PaymentCompleted;
import com.dinasaleh.orders.events.PaymentFailed;
import com.dinasaleh.orders.events.StockRejected;
import com.dinasaleh.orders.events.Topics;
import com.dinasaleh.orders.order.service.CustomerOrder;
import com.dinasaleh.orders.order.service.OrderService;
import com.dinasaleh.orders.order.service.OrderStatus;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import tools.jackson.databind.json.JsonMapper;

/** order-service against a real PostgreSQL and Kafka. The other services are played by the test. */
@SpringBootTest(properties = {
        "spring.datasource.password=replaced-by-testcontainers",
        "app.outbox.delay=100ms"})
@AutoConfigureMockMvc
class OrderFlowTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    @Autowired
    private KafkaContainer kafka;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OrderService orderService;

    @Test
    void createsAnOrderAndPublishesItsEvent() throws Exception {
        UUID orderId = createOrder();

        assertThat(orderService.get(orderId).getTotalAmount()).isEqualByComparingTo("500.00");
        assertThat(orderService.get(orderId).getStatus()).isEqualTo(OrderStatus.PENDING);
        try (TopicReader reader = new TopicReader(kafka.getBootstrapServers(), Topics.ORDER_EVENTS)) {
            await().atMost(TIMEOUT).untilAsserted(() -> assertThat(reader.valuesFor(orderId.toString()))
                    .singleElement()
                    .asString()
                    .contains(EventTypes.ORDER_CREATED, "MOUSE-001"));
        }
    }

    @Test
    void confirmsTheOrderOnceAndIgnoresALaterResult() throws Exception {
        UUID orderId = createOrder();
        var completed = event(EventTypes.PAYMENT_COMPLETED, orderId,
                new PaymentCompleted(UUID.randomUUID(), new BigDecimal("500.00")));
        var lateFailure = event(EventTypes.PAYMENT_FAILED, orderId, new PaymentFailed("too late"));

        send(Topics.PAYMENT_EVENTS, orderId, completed);
        send(Topics.PAYMENT_EVENTS, orderId, completed);
        // Same key, so it is handled after the two above
        send(Topics.PAYMENT_EVENTS, orderId, lateFailure);
        awaitProcessed(lateFailure);

        CustomerOrder order = orderService.get(orderId);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(order.getCancellationReason()).isNull();
    }

    @Test
    void cancelsTheOrderWhenTheStockIsRejected() throws Exception {
        UUID orderId = createOrder();
        var rejected = event(EventTypes.STOCK_REJECTED, orderId, new StockRejected("Not enough stock"));

        send(Topics.INVENTORY_EVENTS, orderId, rejected);
        awaitProcessed(rejected);

        CustomerOrder order = orderService.get(orderId);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getCancellationReason()).isEqualTo("Not enough stock");
    }

    @Test
    void movesAMessageThatIsNotJsonToTheDeadLetterTopic() {
        String key = UUID.randomUUID().toString();
        kafkaTemplate.send(Topics.PAYMENT_EVENTS, key, "this is not json");

        try (TopicReader deadLetters = new TopicReader(kafka.getBootstrapServers(),
                Topics.PAYMENT_EVENTS + Topics.DLT_SUFFIX)) {
            await().atMost(TIMEOUT).untilAsserted(() ->
                    assertThat(deadLetters.valuesFor(key)).containsExactly("this is not json"));
        }
    }

    private UUID createOrder() throws Exception {
        String response = mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":"customer-1","items":[{"sku":"MOUSE-001","quantity":2}]}
                                """))
                .andExpect(status().isAccepted())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return UUID.fromString(jsonMapper.readTree(response).path("id").asString(""));
    }

    private <T> EventEnvelope<T> event(String eventType, UUID orderId, T payload) {
        return new EventEnvelope<>(UUID.randomUUID(), eventType, orderId, "test-correlation", Instant.now(), payload);
    }

    private void send(String topic, UUID key, EventEnvelope<?> event) {
        kafkaTemplate.send(topic, key.toString(), jsonMapper.writeValueAsString(event));
    }

    private void awaitProcessed(EventEnvelope<?> event) {
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(jdbcClient
                .sql("SELECT count(*) FROM processed_events WHERE event_id = :id")
                .param("id", event.eventId())
                .query(Integer.class)
                .single()).isEqualTo(1));
    }

    /** As beans, the containers stop after the application, so its scheduled jobs never lose them. */
    @TestConfiguration(proxyBeanMethods = false)
    static class Containers {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:17");
        }

        @Bean
        @ServiceConnection
        KafkaContainer kafka() {
            return new KafkaContainer("apache/kafka:4.2.2");
        }
    }
}
