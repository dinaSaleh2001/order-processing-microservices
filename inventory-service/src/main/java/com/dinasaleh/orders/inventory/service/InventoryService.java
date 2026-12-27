package com.dinasaleh.orders.inventory.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.dinasaleh.orders.events.EventEnvelope;
import com.dinasaleh.orders.events.EventTypes;
import com.dinasaleh.orders.events.OrderCreated;
import com.dinasaleh.orders.events.OrderItem;
import com.dinasaleh.orders.events.StockRejected;
import com.dinasaleh.orders.events.StockReleased;
import com.dinasaleh.orders.events.StockReserved;
import com.dinasaleh.orders.inventory.messaging.ProcessedEvents;
import com.dinasaleh.orders.inventory.outbox.OutboxRecorder;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryService {

    private static final Logger log = LoggerFactory.getLogger(InventoryService.class);

    private final ProductRepository products;
    private final ReservationRepository reservations;
    private final ProcessedEvents processedEvents;
    private final OutboxRecorder outboxRecorder;

    public InventoryService(ProductRepository products, ReservationRepository reservations,
            ProcessedEvents processedEvents, OutboxRecorder outboxRecorder) {
        this.products = products;
        this.reservations = reservations;
        this.processedEvents = processedEvents;
        this.outboxRecorder = outboxRecorder;
    }

    @Transactional(readOnly = true)
    public List<Product> findAll() {
        return products.findAll(Sort.by("sku"));
    }

    /** Reserves every item of the order, or nothing. */
    @Transactional
    public void reserve(EventEnvelope<OrderCreated> event) {
        if (!processedEvents.markProcessed(event.eventId())) {
            return;
        }
        List<OrderItem> items = event.payload().items();
        Map<String, Product> stock = lockStock(items.stream().map(OrderItem::sku).toList());

        // Check everything before changing anything
        Optional<OrderItem> missing = items.stream()
                .filter(item -> !stock.containsKey(item.sku())
                        || !stock.get(item.sku()).canReserve(item.quantity()))
                .findFirst();
        if (missing.isPresent()) {
            String reason = "Not enough stock for " + missing.get().sku();
            outboxRecorder.record(EventTypes.STOCK_REJECTED, event.orderId(), event.correlationId(),
                    new StockRejected(reason));
            log.info("Order {} rejected: {}", event.orderId(), reason);
            return;
        }

        for (OrderItem item : items) {
            stock.get(item.sku()).reserve(item.quantity());
            reservations.save(new Reservation(event.orderId(), item.sku(), item.quantity()));
        }
        outboxRecorder.record(EventTypes.STOCK_RESERVED, event.orderId(), event.correlationId(),
                new StockReserved(event.payload().totalAmount()));
        log.info("Stock reserved for order {}", event.orderId());
    }

    /** The compensation of the saga: the payment failed, so the reservation is undone. */
    @Transactional
    public void release(UUID eventId, UUID orderId, String correlationId) {
        if (!processedEvents.markProcessed(eventId)) {
            return;
        }
        boolean released = finishReservations(orderId, (product, reservation) -> {
            product.release(reservation.getQuantity());
            reservation.markReleased();
        });
        if (released) {
            outboxRecorder.record(EventTypes.STOCK_RELEASED, orderId, correlationId,
                    new StockReleased("Payment failed"));
            log.info("Stock released for order {}", orderId);
        }
    }

    @Transactional
    public void commit(UUID eventId, UUID orderId) {
        if (!processedEvents.markProcessed(eventId)) {
            return;
        }
        boolean committed = finishReservations(orderId, (product, reservation) -> {
            product.commit(reservation.getQuantity());
            reservation.markCommitted();
        });
        if (committed) {
            log.info("Stock committed for order {}", orderId);
        }
    }

    private boolean finishReservations(UUID orderId, BiConsumer<Product, Reservation> action) {
        List<Reservation> open = reservations.findByOrderIdOrderBySku(orderId).stream()
                .filter(reservation -> reservation.getStatus() == ReservationStatus.RESERVED)
                .toList();
        Map<String, Product> stock = lockStock(open.stream().map(Reservation::getSku).toList());
        open.forEach(reservation -> action.accept(stock.get(reservation.getSku()), reservation));
        return !open.isEmpty();
    }

    private Map<String, Product> lockStock(List<String> skus) {
        return products.lockBySkus(skus).stream()
                .collect(Collectors.toMap(Product::getSku, Function.identity()));
    }
}
