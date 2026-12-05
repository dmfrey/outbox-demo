# outbox-demo

A teaching project for the **Transactional Outbox** pattern with Spring Boot 4, Postgres, RabbitMQ and hexagonal architecture.

## The problem

Placing an order must (1) save the order, (2) email the customer, (3) reserve stock. Doing "save, then publish to the broker" is a *dual write*: crash between the two steps and you get an order nobody hears about (or an event for an order that was rolled back).

## The pattern

```mermaid
sequenceDiagram
    participant C as Client
    participant O as order module
    participant DB as Postgres
    participant R as OutboxRelay
    participant MQ as RabbitMQ
    participant I as inventory
    participant N as notification
    C->>O: POST /orders
    O->>DB: one transaction: INSERT orders + INSERT outbox_message
    O-->>C: 202 Accepted
    R->>DB: SELECT ... FOR UPDATE SKIP LOCKED
    R->>MQ: publish (wait for confirm)
    R->>DB: UPDATE published_at
    MQ->>I: order.placed
    I->>DB: one transaction: INSERT processed_message + reserve stock + INSERT outbox_message
    MQ->>N: order.placed / inventory.stock-*
    N->>N: send email (once, thanks to the inbox)
```

Producer side: write the event to an `outbox_message` row **in the same transaction** as the state change.
Relay: a poller forwards unpublished rows to the broker (**at-least-once**).
Consumer side: record each message id in `processed_message` **in the same transaction** as the work (**idempotent consumer**).

## Where to look

| Concept | File |
|---|---|
| Atomic write (`Propagation.MANDATORY`) | `outbox/.../RecordOutboxMessageService` |
| Business use case that uses it | `order/.../PlaceOrderService` |
| Relay (`SKIP LOCKED`, publisher confirms) | `outbox/.../OutboxRelay`, `OutboxJdbcAdapter`, `RabbitOutboxPublisherAdapter` |
| Idempotent consumer | `outbox/inbox/InboxGuard` + the `*Listener` classes |
| Retries / dead letters | `application.yaml`, `OutboxMessagingConfiguration` |

## Tests (each one is a lesson)

**Unit tests** (milliseconds, no Spring context, no containers): the output ports are replaced by lambdas, which is what the hexagonal structure buys you.

- `OrderTest`, `PlaceOrderServiceTest` - the domain and the use case: save first, then record the outbox row; a failing outbox write propagates (so the transaction rolls back).
- `RecordOutboxMessageServiceTest` - payload becomes JSON; the writer is `Propagation.MANDATORY`.
- `OutboxRelayTest` - publishes then marks published in one transaction; a broker failure marks nothing and rolls back.
- `ReserveStockServiceTest`, `SendOrderEmailServiceTest` - one outcome event per result; one subject per email kind.

**Adapter tests** (one Testcontainers container per technology, each adapter tested against the real thing):

- `OutboxJdbcAdapterTest` - Postgres: ordering, JSONB round trip, batch limit, and `FOR UPDATE SKIP LOCKED` (a second relay does not see rows the first one holds).
- `InboxGuardTest` - Postgres: duplicate deliveries skipped, per-consumer tracking, rollback on failure.
- `StockJdbcAdapterTest`, `OrderJdbcAdapterTest` - Postgres: all-or-nothing reservation; order round trip.
- `RabbitOutboxPublisherAdapterTest` - RabbitMQ: exchange, routing key and message id on the wire.
- `SmtpEmailAdapterTest` - Mailpit: the email really arrives.

**Integration tests** (the whole application):

- `OutboxAtomicityTest` - order and outbox row commit/rollback together; recording outside a transaction is refused.
- `OrderFlowTest` - end to end: order -> stock -> emails, in-stock and out-of-stock.
- `DuplicateDeliveryTest` - the same message delivered twice sends one email.

## Dependency scanning

- **OWASP dependency-check** (`./gradlew dependencyCheckAnalyze`, report in `build/reports/dependency-check-report.html`) compares the resolved dependencies with the National Vulnerability Database and fails on CVSS 7.0 or above (a placeholder - choose your team's severity). Reviewed findings go in `config/dependency-check-suppressions.xml`, each with a reason, an owner and an expiry date. It is not part of `./gradlew build` because it downloads a large database; CI runs it weekly, on demand, and when a `build.gradle` changes (`.github/workflows/security.yml`). Add a free [NVD API key](https://nvd.nist.gov/developers/request-an-api-key) as the repository secret `NVD_API_KEY`; without it the workflow skips the scan with a notice (the plugin cannot run without a key).
- **Dependabot** (`.github/dependabot.yml`) opens weekly pull requests for newer dependency and GitHub Actions versions. Dependabot says "a newer version exists"; dependency-check says "the version you use is vulnerable".

Every `./gradlew test` also writes a JaCoCo coverage report to `build/reports/jacoco/test/html/index.html`; CI shows the totals in the job summary and uploads the full report as an artifact. `./gradlew build` also fails if line coverage drops below a minimum; the value in `build.gradle` (50%) is a **placeholder** - choose the threshold your team will defend (80-85% is a common start) and raise it over time, or try one without editing: `./gradlew build -PcoverageMinimum=0.85`.

Everything except the unit tests runs against Testcontainers (Postgres, RabbitMQ, Mailpit). Docker or Podman is required.

```bash
./gradlew test
./gradlew bootTestRun     # run the app against throwaway containers
```

## Branches

| Branch | What it shows |
|---|---|
| `main` (this one) | The outbox built by hand: `outbox_message` table, `Propagation.MANDATORY` writer, a polling relay with `SKIP LOCKED` and publisher confirms, RabbitMQ listeners and an inbox table for idempotent consumers. Hexagonal (ports & adapters) modules. |
| [`modulith`](../../tree/modulith) | The same scenario on Spring Modulith: the event publication registry replaces the outbox and relay, `@ApplicationModuleListener` replaces the listeners and inbox, `@Externalized` forwards events to RabbitMQ, and module boundaries are verified by a test. Plain packages instead of ports & adapters. |

**Suggested way to learn it:** read this branch first (every moving part is visible), then compare against the framework version: [`main...modulith`](../../compare/main...modulith).

| Concept | Here (`main`) | In `modulith` |
|---|---|---|
| Atomic write of state + event | `PlaceOrderService` -> `RecordOutboxMessageService` | `OrderManagement.place` + `publishEvent` |
| Getting the event to the broker | `OutboxRelay` | `@Externalized` + the registry |
| Idempotent consumers | `InboxGuard` | at-least-once; listeners must be idempotent |
