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

### When a consumer fails

The same flow with the mail server down (default, in-process transport - `FailureAndRetryTest`, and exercise 2 below):

```mermaid
sequenceDiagram
    participant R as OutboxRelay
    participant DB as Postgres
    participant N as notification
    participant S as SMTP server
    loop every poll, until it succeeds
        R->>DB: BEGIN, load unpublished rows (FOR UPDATE SKIP LOCKED)
        R->>N: deliver in-process (same transaction)
        N->>S: send email
        S--xN: connection refused
        N--xR: exception
        R->>DB: ROLLBACK - rows stay unpublished, no inbox record, no stock change
    end
    Note over S: the mail server comes back
    R->>DB: BEGIN, load the same rows
    R->>N: deliver
    N->>S: send email (ok)
    R->>DB: mark published, COMMIT
```

## Before you start

- **Java 25** (the Gradle toolchain downloads it if you only have another JDK).
- **Docker or Podman**, for Testcontainers (zero-setup run, tests) or for `compose.yaml` (persistent run).
- Free local ports: `8080` (app), and for the persistent run `5432` (Postgres), `1025`/`8025` (Mailpit), `5672`/`15672` (RabbitMQ).
- `curl` and any SQL client (or `psql`) to poke at it.

## Try it (about five minutes)

Start the app and its throwaway containers (in-process transport, no RabbitMQ):

```bash
./gradlew bootTestRun
```

The log prints where the containers are (the ports are random), for example:

```
Mailpit (fake SMTP) web UI: http://localhost:49213
Postgres: jdbc:postgresql://localhost:49212/test  user=test password=test
```

**1. Place an order** for something in stock (seed data: `BOOK-1` x10, `MUG-1` x5, `LAPTOP-1` x0):

```bash
curl -s -i -X POST localhost:8080/orders -H 'Content-Type: application/json' \
  -d '{"customerEmail":"you@example.com","lines":[{"sku":"BOOK-1","quantity":2}]}'
```

You should see `202 Accepted`, a `Location: /orders/<id>` header and a body with `"status":"PLACED"`. The request returned *before* stock was reserved or any email was sent - that happens afterwards, through the outbox.

**2. Watch it complete.** `curl -s localhost:8080/orders/<id>` shows `"status":"CONFIRMED"` a second or so later (the relay polls every second).

**3. Look at the emails.** Open the Mailpit URL from the log: two messages to `you@example.com`, *"We received your order ..."* and *"Your order ... is confirmed"*.

**4. Look at the outbox and the inbox.** Connect to Postgres with the URL, user and password from the log:

```sql
SELECT event_type, created_at, published_at FROM outbox_message ORDER BY created_at;
SELECT consumer, message_id FROM processed_message;
SELECT sku, available FROM stock;
```

You should see two outbox rows - `order.placed` and `inventory.stock-reserved` - both with a `published_at` (the relay marked them after delivery); four inbox rows (`inventory.order-placed`, `order.stock-results`, and `notification.order-events` twice - once per message it handled); and `BOOK-1` at `8`. **Each outbox row was written in the same transaction as the change that caused it** (the order, then the reservation) - that is the pattern. The inbox rows are what make a repeat delivery harmless.

**5. Try the other outcome.** Order 99 mugs (`"sku":"MUG-1","quantity":99`): the order ends up `REJECTED`, stock is untouched, and the email is *"... is backordered"*.

Everything vanishes when you stop the app. For a setup that survives restarts, use the persistent run:

```bash
docker compose up -d                                   # or: podman compose up -d
SPRING_PROFILES_ACTIVE=local ./gradlew bootRun         # Mailpit UI: http://localhost:8025
```

## Where to look

| Concept | File |
|---|---|
| Atomic write (`Propagation.MANDATORY`) | `outbox/.../RecordOutboxMessageService` |
| Business use case that uses it | `order/.../PlaceOrderService` |
| Relay (`SKIP LOCKED`, publisher confirms) | `outbox/.../OutboxRelayScheduler` (timer) -> `RelayOutboxMessagesService` (use case), `OutboxJdbcAdapter`, `RabbitOutboxPublisherAdapter` (or `SpringEventOutboxPublisherAdapter` in-process) |
| Idempotent consumer | `outbox/inbox/InboxGuard` + the `*Handler` classes (fed by the `*Listener` / `*EventListener` adapters) |
| Retries / dead letters | `application.yaml`, `OutboxMessagingConfiguration` |

## RabbitMQ is optional

By default there is no RabbitMQ at all: the relay hands each outbox message to the consumers **in-process**, as a Spring application event, and you need nothing but Postgres (and an SMTP server). Run with the `rabbitmq` profile and the very same outbox rows go to the `domain.events` exchange instead:

```bash
SPRING_PROFILES_ACTIVE=rabbitmq ./gradlew bootRun                   # needs a RabbitMQ (spring.rabbitmq.*)
./gradlew bootTestRun --args='--spring.profiles.active=rabbitmq'    # RabbitMQ in a Testcontainers container
```

This is exactly what the hexagonal structure is for - only adapters change, no use case, service or domain class does:

| Port | In-process (default) | RabbitMQ |
|---|---|---|
| `PublishOutboxMessagesPort` (relay -> world) | `SpringEventOutboxPublisherAdapter` publishes an `OutboxMessageRelayed` event | `RabbitOutboxPublisherAdapter` sends to the exchange and waits for confirms |
| consumers (world -> use cases) | `*EventListener` (`@EventListener`) | `*Listener` (`@RabbitListener`) |

Both consumer adapters hand the message to the same `*Handler`, which parses it and runs the use case through `InboxGuard`, so behaviour is identical on either transport.

How it is switched - purely conditionals, nothing probes a broker:

- `application.yaml` excludes Boot's `RabbitAutoConfiguration` unless the `rabbitmq` profile is active. No profile, no `RabbitTemplate` bean.
- Every RabbitMQ adapter (publisher, queues/bindings, listeners) lives in a `*RabbitAutoConfiguration` that is `@ConditionalOnBean(RabbitTemplate.class)`. They are registered auto-configurations, ordered after Boot's Rabbit configuration, because `@ConditionalOnBean` is only reliable there.
- `OutboxInProcessAutoConfiguration` is `@ConditionalOnMissingBean(PublishOutboxMessagesPort.class)`, ordered after the Rabbit one: it is the fallback.

Trade-offs of the in-process transport: the consumers run inside the relay's transaction, so a failing consumer rolls back and retries the batch on the next poll (the inbox makes that safe), but a message that can *never* be processed blocks the relay - RabbitMQ would dead-letter it after a few attempts. And there is no second process to consume: use RabbitMQ when consumers live elsewhere.

Tests mirror this: the default tests start only Postgres and Mailpit; `RabbitModeTest`, `RabbitOrderFlowTest` (the same scenarios as `OrderFlowTest`), `RabbitDuplicateDeliveryTest` and `RabbitOutboxPublisherAdapterTest` activate the `rabbitmq` profile, which also starts a RabbitMQ container (`RabbitContainerConfiguration`). `OutboxPublisherSelectionTest` checks the selection rule with no containers.

## Tests (each one is a lesson)

**Unit tests** (milliseconds, no Spring context, no containers): the output ports are replaced by lambdas, which is what the hexagonal structure buys you.

- `OrderTest`, `PlaceOrderServiceTest` - the domain and the use case: save first, then record the outbox row; a failing outbox write propagates (so the transaction rolls back).
- `RecordOutboxMessageServiceTest` - payload becomes JSON; the writer is `Propagation.MANDATORY`.
- `RelayOutboxMessagesServiceTest` - the relay use case: publishes then marks published in one transaction; a broker failure marks nothing, rolls back and propagates.
- `OutboxRelaySchedulerTest` - the timer adapter: passes the batch size on and never lets a failure stop the schedule.
- `ArchitectureTest` - the architecture itself, see [Architecture rules](#architecture-rules-archunit).
- `PurgeOutboxHistoryServiceTest` - housekeeping: each table is purged after its own retention, and an inbox shorter than the outbox is refused.
- `ReserveStockServiceTest`, `SendOrderEmailServiceTest` - one outcome event per result; one subject per email kind.

**Adapter tests** (one Testcontainers container per technology, each adapter tested against the real thing):

- `OutboxJdbcAdapterTest` - Postgres: ordering, JSONB round trip, batch limit, `FOR UPDATE SKIP LOCKED` (a second relay does not see rows the first one holds), and the purge queries (old published rows go, unpublished rows never do).
- `InboxGuardTest` - Postgres: duplicate deliveries skipped, per-consumer tracking, rollback on failure.
- `StockJdbcAdapterTest`, `OrderJdbcAdapterTest` - Postgres: all-or-nothing reservation; order round trip.
- `RabbitOutboxPublisherAdapterTest` - RabbitMQ: exchange, routing key and message id on the wire.
- `SmtpEmailAdapterTest` - Mailpit: the email really arrives.

**Integration tests** (the whole application):

- `OutboxAtomicityTest` - order and outbox row commit/rollback together; recording outside a transaction is refused.
- `OrderFlowTest` - end to end: order -> stock -> emails, in-stock and out-of-stock.
- `InProcessDuplicateDeliveryTest` / `RabbitDuplicateDeliveryTest` - the same message delivered twice sends one email, on either transport.
- `OutboxMetricsTest` - the backlog gauges follow the table: empty, pending with an aging oldest message, and published messages leaving.
- `FailureAndRetryTest` - the mail server is down: the order is still accepted, the batch rolls back, nothing is lost or half-done, and everything is delivered exactly once when the server returns.

## Failure and retry

`FailureAndRetryTest` takes the mail server down while an order is placed (default, in-process transport):

1. **The order is accepted regardless.** It commits together with its outbox row; email is not part of that transaction.
2. **The batch rolls back as a whole.** The relay runs the consumers inside its own transaction, so a failing consumer undoes the batch: the outbox rows stay unpublished, the inbox records are *not* written, stock is *not* reserved. Nothing is half-done. The relay tries again on every poll.
3. **Exactly-once effect once the server is back.** The next poll succeeds: one email per event and the stock reserved once, although the batch was attempted many times. The attempts are safe because every side effect either committed with the batch or never happened - and, for the cases where a duplicate does slip through (a relay crash after the broker confirmed), the inbox skips it (`*DuplicateDeliveryTest`).

With RabbitMQ the failure handling is different: the listener retries a few times, then the message is dead-lettered instead of blocking anything. The in-process transport's trade-off is the opposite: a message that can *never* succeed blocks the relay. Which you prefer is a real design decision.

## Housekeeping: both tables grow

The pattern leaves history behind: every published event stays in `outbox_message` and every handled message in `processed_message` (the inbox). Neither is read to do work, but both grow with every event. A nightly job (`OutboxHousekeepingScheduler`, an input adapter calling `PurgeOutboxHistoryUseCase`) deletes them after a retention period (`outbox.housekeeping.outbox-retention`, default 7 days; `...inbox-retention`, default 14 days; `...cron`). Both are placeholders.

Two rules the code enforces or follows:

- **Unpublished outbox rows are never deleted** - they are work still to be done (`published_at IS NOT NULL` in the query; tested).
- **The inbox must outlive the outbox.** A duplicate can only occur while the message can still be sent - an unpublished row, or a copy in the broker. Delete the inbox record sooner than that and a late duplicate is processed again, defeating the inbox. So `PurgeOutboxHistoryService` refuses an inbox retention shorter than the outbox retention; in practice add the longest time a message may sit in a queue or dead-letter queue before replay. A migration adds indexes on the two timestamps so the purge does not scan the very tables that grow.

## Observability: is the outbox keeping up?

The failure mode of an outbox is silent. If the relay stops (a bug, a stuck transaction, a broker that never confirms), requests keep succeeding and nothing errors - events just stop leaving. So the backlog is exposed as two metrics (`OutboxMetrics`, an input adapter calling `GetOutboxBacklogUseCase`; read at scrape time from the partial index of unpublished rows, with no extra thread):

| Metric | Meaning |
|---|---|
| `outbox.messages.pending` | rows recorded but not yet published; rises with load, falls back |
| `outbox.oldest.pending.age` (seconds) | how long the oldest has waited - **the one to alert on** |

A healthy relay keeps the age near the poll interval (1 s here); a stuck one makes it grow without bound. Look at it with `GET /actuator/metrics/outbox.oldest.pending.age`, or scrape it with Prometheus (add `micrometer-registry-prometheus` and expose `prometheus`), where it appears as `outbox_oldest_pending_age_seconds` and an alert is one line:

```yaml
- alert: OutboxStuck
  expr: outbox_oldest_pending_age_seconds > 60   # placeholder: a few poll intervals, more than any retry blip
  for: 5m
```

Alert on *age*, not on *count*: a large count during a traffic burst is normal, an old message never is. `OutboxMetricsTest` shows the gauges following the table.

## Break it: five exercises

The fastest way to understand a guarantee is to remove it. Use the persistent run above and **predict the result before you try it.** (Place an order first, as in "Try it", so there is something to look at; the SQL is in step 4.)

**1. Remove the transaction.** In `PlaceOrderService`, delete `@Transactional` from `execute` and restart. Place an order.
*Expected:* the request fails with an error (HTTP 500): `RecordOutboxMessageService` is `Propagation.MANDATORY` and now finds no transaction to join, so it refuses to run. But the order row was already saved on its own - it is in the `orders` table with status `PLACED`, there is no `outbox_message` row, and it will never progress. That is the dual-write problem, caught loudly instead of silently by `MANDATORY` (and it is what `OutboxAtomicityTest` checks). Put the annotation back.

**2. The mail server dies.** `docker compose stop mailpit`, place an order, run the step 4 queries.
*Expected:* the order stays `PLACED`, the outbox rows are unpublished, `processed_message` has no new rows and stock is unchanged. The relay runs the consumers inside its own transaction, so one failing consumer undoes the whole batch, and it retries every second (see the warnings in the log). Now `docker compose start mailpit` - no restart needed: the next poll delivers everything, once. (`FailureAndRetryTest` automates this.)

**3. Replay a delivered message.** Simulate "the relay crashed after the broker confirmed but before it marked the row published":

```sql
UPDATE outbox_message SET published_at = NULL WHERE event_type = 'order.placed';
```

*Expected:* within a second the relay sends that same message again (same id) and marks it published. Nothing else changes: still two emails, stock unchanged, the same inbox rows - each consumer finds the message id in `processed_message` and skips it.

**4. Break the inbox.** Repeat exercise 3 after `DELETE FROM processed_message;`.
*Expected:* now the replay is *not* recognised: the customer gets a second *"We received your order"* email and the stock is reserved a second time (`BOOK-1` drops again). This is what happens if inbox records are deleted before a duplicate can still arrive, and why housekeeping refuses an inbox retention shorter than the outbox retention (`PurgeOutboxHistoryServiceTest`).

**5. Break the architecture.** Add a field `private org.springframework.jdbc.core.simple.JdbcClient jdbc;` to `PlaceOrderService` (a domain service) and run `./gradlew test --tests '*ArchitectureTest'`.
*Expected:* the build fails in about a second, without starting Spring or any container. ArchUnit's message names the rule ("domain does not touch ... JDBC") and the exact class and member that violate it. Remove the field again. This is the point of the exercise: a convention that fails the build does not need a reviewer to remember it.

## Architecture rules (ArchUnit)

The conventions of the hexagonal layout are enforced by `ArchitectureTest`, so they cannot quietly rot. It needs no Spring context or containers - ArchUnit reads the compiled classes - and runs in about a second.

| Rule | What it protects |
|---|---|
| `onionArchitecture()`: models <- ports and services <- adapters, adapters unaware of each other | dependencies point inward; transports are swappable (the in-process and RabbitMQ adapters never touch) |
| Domain models depend only on `java..` | the model stays plain records |
| Domain does not touch web, JDBC, AMQP, mail, scheduling or `adapter..` | the core knows no technology |
| `port.in` = `*UseCase` interfaces, `port.out` = `*Port` interfaces, services `@Service`, `*Service`, implement a use case | the naming and shape conventions |
| Input adapters call only use cases (no `port.out`, no services, no output adapters) | input adapters stay thin |
| Output adapters never call use cases or services | they implement ports; they do not call back in |
| Features do not depend on each other; they reach the outbox only through its input ports, the inbox, the relayed-message event and its queue configuration; the outbox knows none of them; no cycles | features stay independent and communicate through events |
| No field injection | constructor injection only |

ArchUnit has `layeredArchitecture()` and `onionArchitecture()` but no dedicated *hexagonal* rule. The onion rule expresses the same inward dependency idea, with the ports placed in the same ring as the use-case services; the distinction that is specific to hexagonal - *input* adapters see only input ports, *output* adapters implement output ports - is added by the custom rules above. (Alternative: jMolecules' `@PrimaryPort` / `@SecondaryPort` annotations with its ArchUnit rules; it adds a second vocabulary, so this project sticks to plain ArchUnit.)

**What it found when it was introduced.** The relay used to be one class in `domain.service` holding a `@Scheduled` timer, a `@Value` setting and error logging - an input adapter living in the domain. It is now `OutboxRelayScheduler` (the timer, in `adapter/in/scheduling`) calling `RelayOutboxMessagesUseCase`, implemented by `RelayOutboxMessagesService`. Twice an *output* port used a type nested inside an *input* port (`LoadOutboxBacklogPort` returned `GetOutboxBacklogUseCase.OutboxBacklog`; `ReserveStockPort` took `ReserveStockUseCase.Line`), which makes an output adapter depend on the input side; both types are now domain models (`OutboxBacklog`, `ReservationLine`) that the ports share. The first run also showed that a rule can be wrong, not only the code: it tripped on a compiler-generated helper class beside a service (rules now look at top-level classes), and on an `@AutoConfiguration(after = ...)` ordering reference between the in-process and RabbitMQ adapters, which is metadata, not a call (allowed by name, with a comment). Two deliberate exceptions remain, written into the rule: domain services may use Spring's `@Service` and transaction API (a use case is a transaction boundary) and Jackson (the outbox payload is JSON).

## Dependency scanning

- **OWASP dependency-check** (`./gradlew dependencyCheckAnalyze`, report in `build/reports/dependency-check-report.html`) compares the resolved dependencies with the National Vulnerability Database and fails on CVSS 7.0 or above (a placeholder - choose your team's severity). Reviewed findings go in `config/dependency-check-suppressions.xml`, each with a reason, an owner and an expiry date. It is not part of `./gradlew build` because it downloads a large database; CI runs it weekly, on demand, and when a `build.gradle` changes (`.github/workflows/security.yml`). Add a free [NVD API key](https://nvd.nist.gov/developers/request-an-api-key) as the repository secret `NVD_API_KEY`; without it the workflow skips the scan with a notice (the plugin cannot run without a key).
- **Dependabot** (`.github/dependabot.yml`) opens weekly pull requests for newer dependency and GitHub Actions versions. Dependabot says "a newer version exists"; dependency-check says "the version you use is vulnerable".

Every `./gradlew test` also writes a JaCoCo coverage report to `build/reports/jacoco/test/html/index.html`; CI shows the totals in the job summary and uploads the full report as an artifact. `./gradlew build` also fails if line coverage drops below a minimum; the value in `build.gradle` (50%) is a **placeholder** - choose the threshold your team will defend (80-85% is a common start) and raise it over time, or try one without editing: `./gradlew build -PcoverageMinimum=0.85`.

Everything except the unit tests runs against Testcontainers: Postgres and Mailpit, plus RabbitMQ in the `rabbitmq`-profile tests. Docker or Podman is required.

```bash
./gradlew test
./gradlew bootTestRun     # run the app against throwaway containers
```

## When not to use this

An outbox is a cost: an extra table, a relay to run and watch, at-least-once delivery that forces every consumer to be idempotent, and housekeeping. It is worth it when losing or duplicating an event is expensive. Think twice when:

- **Nothing outside your database needs to hear about the change.** If a single transaction covers everything, you do not have the dual-write problem.
- **Losing an occasional event is acceptable** (a best-effort analytics ping, a cache invalidation that also expires on its own). "Save, then publish" is simpler and fails rarely.
- **You can publish *from the database*.** Change-data-capture (for example Debezium reading the write-ahead log) gives the same guarantee without a polling relay, at the price of running more infrastructure.
- **The event rate is very high.** A polling relay and one row per event become the bottleneck; look at CDC or a log-based design.
- **You cannot make consumers idempotent.** Without that, at-least-once turns into "sometimes twice" - fix the consumer first.

## Glossary

- **Dual write** - writing to two systems (database and broker) with no shared transaction; a crash between them leaves them inconsistent.
- **Transactional outbox** - an event table written in the same transaction as the state change; a separate process forwards it to the broker.
- **Relay** - the process that reads unpublished outbox rows and publishes them.
- **At-least-once delivery** - every message arrives, but possibly more than once.
- **Idempotent consumer / inbox** - a consumer that records the ids of messages it has handled, so a repeat is skipped.
- **Dead-letter queue** - where a broker puts messages that keep failing, instead of redelivering forever.
- **Change-data-capture (CDC)** - reading the database's own change log to publish events, an alternative to a polling relay.

## Branches

Four branches tell one story. Start here, then compare.

| Branch | What it shows |
|---|---|
| `main` (this one) | The outbox built by hand: `outbox_message` table, `Propagation.MANDATORY` writer, a polling relay with `SKIP LOCKED` and publisher confirms, an inbox table for idempotent consumers, and hexagonal (ports & adapters) modules. RabbitMQ is optional: in-process by default, RabbitMQ with the `rabbitmq` profile. |
| [`modulith`](../../tree/modulith) | The same scenario on Spring Modulith: the event publication registry replaces the outbox and relay, `@ApplicationModuleListener` replaces the listeners and inbox, `@Externalized` forwards events to RabbitMQ, and module boundaries are verified by a test. Plain packages instead of ports & adapters. |
| [`modulith-optional-rabbitmq`](../../tree/modulith-optional-rabbitmq) | `modulith` with RabbitMQ made optional: events are delivered in-process by default, and externalized to RabbitMQ only when a `RabbitTemplate` bean exists (`rabbitmq` profile). Compare: [`modulith...modulith-optional-rabbitmq`](../../compare/modulith...modulith-optional-rabbitmq). |
| [`modulith-gradle-modules`](../../tree/modulith-gradle-modules) | `modulith` split into Gradle sub-modules with a dependency-free, publishable `events` library, each module modelling the data the way it needs, and `notification` extracted into its own service (`notification-service`) to show "start with a monolith, break something out". RabbitMQ is optional here too, so the branch walks the whole [graduation path](#the-graduation-path), and it also carries two operational lessons: [failure and retry](../../tree/modulith-gradle-modules#failure-and-retry-what-the-outbox-is-for) and [housekeeping](../../tree/modulith-gradle-modules#housekeeping-the-outbox-table-grows). Compare: [`modulith...modulith-gradle-modules`](../../compare/modulith...modulith-gradle-modules). |

### What each branch has

| | `main` | `modulith` | `modulith-optional-rabbitmq` | `modulith-gradle-modules` |
|---|---|---|---|---|
| Event delivery | hand-rolled outbox + relay + inbox | Modulith event registry | Modulith event registry | Modulith event registry |
| RabbitMQ | optional (profile) | always on | optional (profile) | optional (profile); required for `notification-service` |
| Structure | hexagonal modules | packages per module | packages per module | Gradle sub-modules + extracted service |
| Unit tests | yes | yes | yes | yes, per module |
| Testcontainers tests | Postgres, RabbitMQ, Mailpit | Postgres, RabbitMQ, Mailpit | Postgres, Mailpit (RabbitMQ with the profile) | per module + app |
| JaCoCo coverage + placeholder threshold | yes | yes | yes | per module + aggregate |
| Failure/retry demo (mail server down, delivered late) | yes (`FailureAndRetryTest`: batch rolls back, inbox keeps it exactly-once) | - | - | yes (`FailureAndRetryTest`: incomplete publications resubmitted) |
| Architecture rules (ArchUnit) | yes (`ArchitectureTest`, hexagonal layout) | - | - | yes (`ArchitectureTest`, module boundaries) |
| Observability (backlog gauges + alert example) | yes (`OutboxMetrics`) | - | - | yes (`OutboxMetrics`) |
| Outbox housekeeping (retention) | yes (outbox + inbox purge) | - | - | yes (`CompletedPublicationsCleanup`) |
| OWASP dependency-check + Dependabot | yes | yes | yes | yes |
| Spring Boot / Java / Gradle | 4.2.0 / 25 / 9.9.3 | 4.2.0 / 25 / 9.9.3 | 4.2.0 / 25 / 9.9.3 | 4.2.0 / 25 / 9.9.3 |

### The graduation path

If you want the realm of possibilities rather than a comparison, `modulith-gradle-modules` is the recommended route. It is one branch, three stages, and the business code does not change between them:

| Stage | What runs | How | Needs |
|---|---|---|---|
| **1. Modular monolith, Spring events only** (default) | One app; events travel in-process, made durable by Modulith's event publication registry (the outbox). | `./gradlew :app:bootRun` | Postgres, SMTP |
| **2. Add RabbitMQ** | Same app; events are *also* externalised to the broker. | `SPRING_PROFILES_ACTIVE=rabbitmq ./gradlew :app:bootRun` | + RabbitMQ |
| **3. Separate apps with specific functionality** | `notification-service` consumes from the broker; the monolith stops sending emails itself. | start `notification-service`, set `notification.in-process.enabled=false` in the monolith | stage 2 (the broker is how the service gets its events) |

Stage 3 requires stage 2. Details, and how "optional" works, are in the [branch README](../../tree/modulith-gradle-modules#the-graduation-path). The other branches fill in the "why" behind each stage: `main` builds the outbox by hand, `modulith` replaces it with the framework, and `modulith-optional-rabbitmq` is the small focused version of stage 2.

Two lessons on that branch apply to *running* an outbox, whatever the stage:

- **[Failure and retry](../../tree/modulith-gradle-modules#failure-and-retry-what-the-outbox-is-for)** (`FailureAndRetryTest`): take the mail server down while an order is placed. The order still completes, the notification publications stay incomplete in `event_publication`, and they are delivered when the server is back. This is what the outbox is for - and the at-least-once caveat (a retry can repeat a half-finished delivery) is why consumers should be idempotent.
- **[Housekeeping](../../tree/modulith-gradle-modules#housekeeping-the-outbox-table-grows)** (`CompletedPublicationsCleanupTest`): every delivered event leaves a completed row, so the table grows forever unless you delete it after a retention period (a scheduled cleanup) or choose `spring.modulith.events.completion-mode` (`delete` / `archive`).

**Suggested way to learn it:** read this branch first (every moving part is visible), then compare against the framework version: [`main...modulith`](../../compare/main...modulith). After that, `modulith-optional-rabbitmq` shows how little changes when the broker becomes optional, and `modulith-gradle-modules` shows the next step when a module outgrows the monolith.

| Concept | Here (`main`) | In `modulith` |
|---|---|---|
| Atomic write of state + event | `PlaceOrderService` -> `RecordOutboxMessageService` | `OrderManagement.place` + `publishEvent` |
| Getting the event to the broker | `OutboxRelayScheduler` + `RelayOutboxMessagesService` | `@Externalized` + the registry |
| Idempotent consumers | `InboxGuard` | at-least-once; listeners must be idempotent |
