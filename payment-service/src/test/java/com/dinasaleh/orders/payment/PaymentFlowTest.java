package com.dinasaleh.orders.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.dinasaleh.orders.events.EventEnvelope;
import com.dinasaleh.orders.events.EventTypes;
import com.dinasaleh.orders.events.StockReserved;
import com.dinasaleh.orders.events.Topics;
import com.dinasaleh.orders.payment.service.Payment;
import com.dinasaleh.orders.payment.service.PaymentStatus;
import com.dinasaleh.orders.payment.service.PaymentStore;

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

/** payment-service against a real PostgreSQL and Kafka. The other services are played by the test. */
@SpringBootTest(properties = {
        "spring.datasource.password=replaced-by-testcontainers",
        "app.outbox.delay=100ms"})
class PaymentFlowTest {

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
    private PaymentStore paymentStore;

    @Test
    void takesThePaymentOnceWhenTheSameEventArrivesTwice() {
        UUID orderId = UUID.randomUUID();
        var reserved = stockReserved(orderId, "500.00");
        var marker = stockReserved(UUID.randomUUID(), "10.00");

        send(Topics.INVENTORY_EVENTS, orderId, reserved);
        send(Topics.INVENTORY_EVENTS, orderId, reserved);
        // Same key, so it is handled after the two above
        send(Topics.INVENTORY_EVENTS, orderId, marker);
        awaitProcessed(marker);

        assertThat(paymentStore.findByOrderId(orderId)).map(Payment::getStatus).contains(PaymentStatus.COMPLETED);
        assertThat(outboxEventTypes(orderId)).containsExactly(EventTypes.PAYMENT_COMPLETED);
    }

    @Test
    void publishesAFailureForAnAmountAboveTheLimit() {
        UUID orderId = UUID.randomUUID();

        send(Topics.INVENTORY_EVENTS, orderId, stockReserved(orderId, "16000.00"));

        try (TopicReader reader = new TopicReader(kafka.getBootstrapServers(), Topics.PAYMENT_EVENTS)) {
            await().atMost(TIMEOUT).untilAsserted(() -> assertThat(reader.valuesFor(orderId.toString()))
                    .singleElement()
                    .asString()
                    .contains(EventTypes.PAYMENT_FAILED));
        }
        assertThat(paymentStore.findByOrderId(orderId)).map(Payment::getStatus).contains(PaymentStatus.FAILED);
    }

    @Test
    void movesAMessageThatIsNotJsonToTheDeadLetterTopic() {
        String key = UUID.randomUUID().toString();
        kafkaTemplate.send(Topics.INVENTORY_EVENTS, key, "this is not json");

        try (TopicReader deadLetters = new TopicReader(kafka.getBootstrapServers(),
                Topics.INVENTORY_EVENTS + Topics.DLT_SUFFIX)) {
            await().atMost(TIMEOUT).untilAsserted(() ->
                    assertThat(deadLetters.valuesFor(key)).containsExactly("this is not json"));
        }
    }

    private EventEnvelope<StockReserved> stockReserved(UUID orderId, String amount) {
        return event(EventTypes.STOCK_RESERVED, orderId, new StockReserved(new BigDecimal(amount)));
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
