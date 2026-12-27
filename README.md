# Order Processing Microservices

Three Spring Boot services that place an order with Kafka events and a choreographed saga.

## The problem

Placing an order touches the order itself, the stock and the payment. Each belongs to a different
service with its own database, so one database transaction cannot cover them all. If the payment
fails after the stock was reserved, the stock must be released, even if a service restarts halfway.

## Architecture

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

Java 21, Spring Boot 4.1, Spring for Apache Kafka, PostgreSQL, Flyway, Testcontainers, Docker.

| Topic | Events | Producer | Consumers that act on them |
| --- | --- | --- | --- |
| `orders.events` | OrderCreated | order | inventory |
| `inventory.events` | StockReserved, StockRejected, StockReleased | inventory | payment (StockReserved), order (StockRejected) |
| `payments.events` | PaymentCompleted, PaymentFailed | payment | order, inventory |

The order ID is the message key, so the events of one order stay in sequence on one partition.
No service acts on StockReleased yet. A message that cannot be processed goes to `<topic>.DLT`.

## The saga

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
    P--)O: PaymentCompleted
    P--)I: PaymentCompleted
    O->>O: CONFIRMED
    I->>I: commit the reservation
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

If the stock is not enough, `inventory-service` publishes `StockRejected` and the order becomes
`CANCELLED`. No payment is taken.

## Decisions

| Decision | Reason |
| --- | --- |
| One database per service | A service never reads another service's tables. |
| Choreography, not an orchestrator | Three services and a short flow do not need a central coordinator. |
| Transactional outbox | The change and its event are saved together, so an event is not lost when Kafka is down. |
| One publisher at a time (PostgreSQL advisory lock) | With several instances, events of one order still leave in the order they were saved. |
| Idempotent consumers | Kafka can deliver an event twice. The event ID is inserted into `processed_events` in the same transaction as the change. |
| Products locked in SKU order | Two orders cannot take the last item, and they cannot deadlock. |
| All-or-nothing reservation | An order is never half reserved. |
| Final statuses do not change | A late or repeated event cannot turn a cancelled order into a confirmed one. |
| No database transaction during the payment call | A slow provider must not hold database connections. The order ID is the provider's idempotency reference. |
| Prices come from the server | A client must not choose what it pays. |
| Two product tables | `order-service` keeps SKU, name and price; `inventory-service` keeps SKU, name and stock. The copy is on purpose: an order can be priced without calling another service. The price is stored on each order line. The cost is that a new product must be added in both places. |
| Events as JSON strings | The messages carry no Java class names, and the consumer chooses the type from `eventType`. |
| Three attempts, then a dead-letter topic | A bad message does not block its partition. Broken JSON is not retried. |

`common-events` holds only the event records and constants. The outbox, the listener setup and the
error handling are repeated in each service, so that the services share a contract and no behaviour.

## Run it

You need Docker with Compose. Java 21 and Maven are needed only to build and test outside Docker.

1. `cp .env.example .env` and replace the values.
2. `docker compose up --build -d --wait`

| Service | Address |
| --- | --- |
| order-service | http://localhost:8080 |
| inventory-service | http://localhost:8081 |
| payment-service | http://localhost:8082 |

The database passwords are set only when the database volume is first created. After changing them,
run `docker compose down -v`, which deletes the data. Kafka has no volume, so its messages are lost
when its container is removed.

Stock at the start:

| SKU | Price | Stock |
| --- | --- | --- |
| `LAPTOP-001` | 8000.00 | 10 |
| `MONITOR-001` | 4500.00 | 5 |
| `MOUSE-001` | 250.00 | 100 |

## API

| Service | Method and path | Result |
| --- | --- | --- |
| order | `POST /api/v1/orders` | 202 with the order, 400 for invalid input or an unknown SKU |
| order | `GET /api/v1/orders/{id}` | 200, or 404 |
| inventory | `GET /api/v1/products` | 200 with the available and reserved stock |
| payment | `GET /api/v1/payments/{orderId}` | 200, or 404 |

An order has 1 to 20 items, a quantity of 1 to 100 per item, no SKU twice, and a `customerId` of at
most 64 characters. Errors are returned as `ProblemDetail`.

## Walk-through

Each POST answers `202` with `PENDING`. Read the order again, using the `id` from the answer, to see
how it ended.

**1. A normal order** ends as `CONFIRMED`:

```bash
curl -i http://localhost:8080/api/v1/orders -H "Content-Type: application/json" \
  -H "X-Correlation-Id: demo-1" \
  -d '{"customerId":"customer-1","items":[{"sku":"MOUSE-001","quantity":2}]}'

curl http://localhost:8080/api/v1/orders/<id>
curl http://localhost:8082/api/v1/payments/<id>
```

**2. A payment above 10,000.00** ends as `CANCELLED`, and the reserved laptops become available again:

```bash
curl -i http://localhost:8080/api/v1/orders -H "Content-Type: application/json" \
  -d '{"customerId":"customer-1","items":[{"sku":"LAPTOP-001","quantity":2}]}'

curl http://localhost:8081/api/v1/products
```

**3. More than the stock** ends as `CANCELLED`, with no payment:

```bash
curl -i http://localhost:8080/api/v1/orders -H "Content-Type: application/json" \
  -d '{"customerId":"customer-1","items":[{"sku":"MONITOR-001","quantity":100}]}'
```

The correlation ID goes from the header into the events, and every service writes it in its log
lines: `docker compose logs | grep demo-1`.

The script `./scripts/smoke-test.sh` runs the three cases and checks the results. It needs `curl`,
`jq` and the running stack.

## Tests

```bash
mvn verify
```

Docker must be running: the integration tests start PostgreSQL and Kafka with Testcontainers.

| Level | What it covers |
| --- | --- |
| Unit | Order status rules, stock rules, payment provider and payment service |
| Web slice | Status codes and validation |
| Integration, per service | Consuming events changes the database and publishes through the outbox; duplicate events; broken messages reach the dead-letter topic; a failed payment releases the stock |
| Smoke test | The three cases against the whole Compose stack |

GitHub Actions runs the tests and then the smoke test on each push and pull request.

## Kubernetes

`k8s/` contains plain manifests with kustomize, written with OpenShift's `restricted-v2` rules in
mind: non-root, no fixed user ID, no added capabilities, probes and resource limits.
**They have not been run on a cluster.**

PostgreSQL (with the three databases and users) and Kafka must already exist; the manifests do not
install them.

1. Build the three images, push them to your registry and set the image names in `k8s/`.
2. Set the addresses in `k8s/configmap.yaml`.
3. `kubectl create namespace order-processing`
4. Create the Secret, using `k8s/secret.example.yaml` as the example.
5. `kubectl apply -k k8s`

## Project structure

| Path | Contents |
| --- | --- |
| `common-events` | Event envelope, payload records, topic and type names |
| `order-service` | Orders, price list, order status |
| `inventory-service` | Stock and reservations |
| `payment-service` | Payments and the provider interface |
| `docker/postgres` | Script that creates the databases and users |
| `k8s` | Kubernetes manifests |
| `scripts` | Smoke test |

Inside a service: `api` (REST), `service` (rules and persistence), `messaging` (Kafka listener),
`outbox` (publishing), `config`; `payment-service` also has `provider`.

## Known limits and next steps

- No `Idempotency-Key` on `POST /api/v1/orders`: a client that repeats a request creates a second order.
- No timeout for the saga. If a message ends in a dead-letter topic, the order stays `PENDING` and
  stock may stay reserved. Dead-letter topics are not read back automatically.
- The payment provider is simulated. A real one also needs a way to check a charge whose result is unknown.
- No authentication, API gateway, TLS, distributed tracing or schema registry.
- `processed_events` and published outbox rows are never deleted.
- One publisher at a time limits the publishing rate of a service.
- Topics have replication factor 1, which suits a single local broker only.
