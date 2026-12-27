package com.dinasaleh.orders.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.dinasaleh.orders.events.EventEnvelope;
import com.dinasaleh.orders.events.EventTypes;
import com.dinasaleh.orders.events.OrderCreated;
import com.dinasaleh.orders.events.OrderItem;
import com.dinasaleh.orders.events.PaymentCompleted;
import com.dinasaleh.orders.events.PaymentFailed;
import com.dinasaleh.orders.events.Topics;
import com.dinasaleh.orders.inventory.service.Product;
import com.dinasaleh.orders.inventory.service.ProductRepository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import tools.jackson.databind.json.JsonMapper;

/** inventory-service against a real PostgreSQL and Kafka. The other services are played by the test. */
@SpringBootTest(properties = {
        "spring.datasource.password=replaced-by-testcontainers",
        "app.outbox.delay=100ms"})
class InventoryFlowTest {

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
    private ProductRepository products;

    @Test
    void reservesOnceWhenTheSameEventArrivesTwice() {
        Product before = mouse();
        UUID orderId = UUID.randomUUID();
        var created = orderCreated(orderId, new OrderItem("MOUSE-001", 2));
        var marker = orderCreated(UUID.randomUUID(), new OrderItem("MOUSE-001", 1));

        send(Topics.ORDER_EVENTS, orderId, created);
        send(Topics.ORDER_EVENTS, orderId, created);
        // Same key, so it is handled after the two above
        send(Topics.ORDER_EVENTS, orderId, marker);
        awaitProcessed(marker);

        assertThat(mouse().getAvailable()).isEqualTo(before.getAvailable() - 3);
        assertThat(mouse().getReserved()).isEqualTo(before.getReserved() + 3);
        assertThat(reservationStatuses(orderId)).containsExactly("RESERVED");
        assertThat(outboxEventTypes(orderId)).containsExactly(EventTypes.STOCK_RESERVED);
    }

    @Test
    void releasesTheStockWhenThePaymentFails() {
        Product before = mouse();
        UUID orderId = UUID.randomUUID();
        send(Topics.ORDER_EVENTS, orderId, orderCreated(orderId, new OrderItem("MOUSE-001", 4)));
        awaitOutbox(orderId, EventTypes.STOCK_RESERVED);

        send(Topics.PAYMENT_EVENTS, orderId,
                event(EventTypes.PAYMENT_FAILED, orderId, new PaymentFailed("declined")));

        try (TopicReader reader = new TopicReader(kafka.getBootstrapServers(), Topics.INVENTORY_EVENTS)) {
            await().atMost(TIMEOUT).untilAsserted(() -> assertThat(reader.valuesFor(orderId.toString()))
                    .anyMatch(value -> value.contains(EventTypes.STOCK_RELEASED)));
        }
        assertThat(mouse().getAvailable()).isEqualTo(before.getAvailable());
        assertThat(mouse().getReserved()).isEqualTo(before.getReserved());
        assertThat(reservationStatuses(orderId)).containsExactly("RELEASED");
    }

    @Test
    void commitsTheStockWhenThePaymentSucceeds() {
        Product before = mouse();
        UUID orderId = UUID.randomUUID();
        send(Topics.ORDER_EVENTS, orderId, orderCreated(orderId, new OrderItem("MOUSE-001", 5)));
        awaitOutbox(orderId, EventTypes.STOCK_RESERVED);

        var completed = event(EventTypes.PAYMENT_COMPLETED, orderId,
                new PaymentCompleted(UUID.randomUUID(), new BigDecimal("1250.00")));
        send(Topics.PAYMENT_EVENTS, orderId, completed);
        awaitProcessed(completed);

        assertThat(mouse().getAvailable()).isEqualTo(before.getAvailable() - 5);
        assertThat(mouse().getReserved()).isEqualTo(before.getReserved());
        assertThat(reservationStatuses(orderId)).containsExactly("COMMITTED");
    }

    @Test
    void reservesNothingWhenOneItemIsNotInStock() {
        Product before = mouse();
        UUID orderId = UUID.randomUUID();
        var created = orderCreated(orderId, new OrderItem("MOUSE-001", 1), new OrderItem("MONITOR-001", 100));

        send(Topics.ORDER_EVENTS, orderId, created);
        awaitProcessed(created);

        assertThat(mouse().getAvailable()).isEqualTo(before.getAvailable());
        assertThat(reservationStatuses(orderId)).isEmpty();
        assertThat(outboxEventTypes(orderId)).containsExactly(EventTypes.STOCK_REJECTED);
    }

    @Test
    void movesAMessageThatIsNotJsonToTheDeadLetterTopic() {
        String key = UUID.randomUUID().toString();
        kafkaTemplate.send(Topics.ORDER_EVENTS, key, "this is not json");

        try (TopicReader deadLetters = new TopicReader(kafka.getBootstrapServers(),
                Topics.ORDER_EVENTS + Topics.DLT_SUFFIX)) {
            await().atMost(TIMEOUT).untilAsserted(() ->
                    assertThat(deadLetters.valuesFor(key)).containsExactly("this is not json"));
        }
    }

    private EventEnvelope<OrderCreated> orderCreated(UUID orderId, OrderItem... items) {
        return event(EventTypes.ORDER_CREATED, orderId,
                new OrderCreated("customer-1", List.of(items), new BigDecimal("500.00")));
    }

    private Product mouse() {
        return products.findById("MOUSE-001").orElseThrow();
    }

    private List<String> reservationStatuses(UUID orderId) {
        return jdbcClient.sql("SELECT status FROM reservations WHERE order_id = :id ORDER BY sku")
                .param("id", orderId)
                .query(String.class)
                .list();
    }

    private void awaitOutbox(UUID orderId, String eventType) {
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(outboxEventTypes(orderId)).contains(eventType));
    }

    private List<String> outboxEventTypes(UUID orderId) {
        return jdbcClient.sql("SELECT event_type FROM outbox_events WHERE order_id = :id ORDER BY id")
                .param("id", orderId)
                .query(String.class)
                .list();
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
