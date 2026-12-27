package com.dinasaleh.orders.order.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

/** Not called Order, which is a reserved word in queries. */
@Entity
@Table(name = "orders")
public class CustomerOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private String customerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderStatus status;

    @Column(name = "cancellation_reason")
    private String cancellationReason;

    @Column(name = "total_amount", nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal totalAmount;

    @Column(name = "correlation_id", nullable = false, updatable = false)
    private String correlationId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "order_items", joinColumns = @JoinColumn(name = "order_id"))
    private List<OrderLine> lines = new ArrayList<>();

    /** For JPA only. */
    protected CustomerOrder() {
    }

    public static CustomerOrder pending(String customerId, List<OrderLine> lines, String correlationId) {
        CustomerOrder order = new CustomerOrder();
        order.customerId = customerId;
        order.lines.addAll(lines);
        order.totalAmount = lines.stream().map(OrderLine::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        order.status = OrderStatus.PENDING;
        order.correlationId = correlationId;
        order.createdAt = now();
        order.updatedAt = order.createdAt;
        return order;
    }

    /** @return false if the order already has its final status */
    public boolean confirm() {
        return finish(OrderStatus.CONFIRMED, null);
    }

    /** @return false if the order already has its final status */
    public boolean cancel(String reason) {
        return finish(OrderStatus.CANCELLED, reason);
    }

    // A late or repeated event must not change a final status
    private boolean finish(OrderStatus finalStatus, String reason) {
        if (status != OrderStatus.PENDING) {
            return false;
        }
        status = finalStatus;
        cancellationReason = reason;
        updatedAt = now();
        return true;
    }

    // PostgreSQL keeps microseconds; cutting here keeps the first response equal to later reads
    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public UUID getId() {
        return id;
    }

    public String getCustomerId() {
        return customerId;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public String getCancellationReason() {
        return cancellationReason;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public List<OrderLine> getLines() {
        return lines;
    }
}
