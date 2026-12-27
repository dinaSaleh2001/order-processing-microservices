# Order Processing Microservices: design and plan

## 1. Problem

Placing an order touches several parts of a business: the order itself, the stock and the payment. Each part belongs to a different service with its own database, so one database transaction cannot cover them all. If the payment fails after the stock was reserved, the stock must be released, even if a service restarts halfway.

This project solves that with events and a choreographed saga.

## 2. Architecture

```mermaid
flowchart LR
    client[Client] -->|REST| order[order-service :8080]
    order --> odb[(orders DB)]
    inventory[inventory-service :8081] --> idb[(inventory DB)]
    payment[payment-service :8082] --> pdb[(payments DB)]
    order <-->|events| kafka{{Apache Kafka}}
    inventory <-->|events| kafka
    payment <-->|events| kafka
```

| Module | Role |
| --- | --- |
| `common-events` | The event envelope and payload records shared by the services. |
| `order-service` | Accepts orders, tracks their status, and reacts to the results of the other services. |
| `inventory-service` | Reserves stock, and releases it when a payment fails. |
| `payment-service` | Takes the payment through a simulated provider. |

## 3. Saga

Successful order:

```mermaid
sequenceDiagram
    participant C as Client
    participant O as order-service
    participant I as inventory-service
    participant P as payment-service
    C->>O: POST /api/v1/orders
    O-->>C: 202 PENDING
    O--)I: OrderCreated
    I--)P: StockReserved
    I--)O: StockReserved
    P--)O: PaymentCompleted
    O->>O: CONFIRMED
```

Failed payment:

```mermaid
sequenceDiagram
    participant O as order-service
    participant I as inventory-service
    participant P as payment-service
    O--)I: OrderCreated
    I--)P: StockReserved
    P--)O: PaymentFailed
    P--)I: PaymentFailed
    O->>O: CANCELLED
    I->>I: release the stock (compensation)
```

If the stock is not enough, `inventory-service` publishes `StockRejected` and the order becomes `CANCELLED`. No payment is taken.

## 4. Topics

| Topic | Events | Producer | Consumers |
| --- | --- | --- | --- |
| `orders.events` | OrderCreated | order | inventory |
| `inventory.events` | StockReserved, StockRejected, StockReleased | inventory | order, payment |
| `payments.events` | PaymentCompleted, PaymentFailed | payment | order, inventory |

The order ID is the message key, so the events of one order stay in sequence on one partition. A message that keeps failing goes to a dead-letter topic with the `.DLT` suffix.

## 5. Key decisions

1. **One database per service.** A service never reads another service's tables.
2. **Choreography instead of an orchestrator.** Three services and a short flow do not need a central coordinator. With more steps, an orchestrator would be easier to follow.
3. **Transactional outbox.** The state change and the event are saved in one transaction, and a scheduled job publishes the event to Kafka.
4. **Idempotent consumers.** Kafka can deliver an event more than once. Each service saves the event ID in a `processed_events` table, in the same transaction as the change it causes.
5. **Safe stock updates.** A product row is locked while its stock changes, so two orders cannot take the last item. Rows are locked in product order to avoid deadlocks.
6. **Eventual consistency.** The API answers 202 with `PENDING`. The client reads the order again to see the final status.

## 6. REST API

| Service | Method and path | Result |
| --- | --- | --- |
| order | `POST /api/v1/orders` | 202 with the order ID |
| order | `GET /api/v1/orders/{id}` | 200, or 404 |
| inventory | `GET /api/v1/products` | 200 with the available and reserved stock |
| payment | `GET /api/v1/payments/{orderId}` | 200, or 404 |

The simulated payment provider declines any order above 10,000.00, so that the failure path is easy to demonstrate.

## 7. Tests

| Level | What it proves |
| --- | --- |
| Unit | Order status rules, stock rules, payment rules |
| Web slice | Status codes and validation |
| Integration, per service | Consuming an event changes the database and writes an outbox event, with PostgreSQL and Kafka in Testcontainers |
| Duplicate event | The same event twice changes the data once |

## 8. Delivery

- Docker Compose for local use
- GitHub Actions for build and tests
- Kubernetes manifests that also suit OpenShift: non-root containers, readiness and liveness probes, resource limits

## 9. Out of scope for now

- API gateway and authentication
- Distributed tracing
- Schema registry
