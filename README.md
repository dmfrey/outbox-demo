# outbox-demo (`modulith-gradle-modules` branch)

Start with a modular monolith, split a module out only when it earns it.

**See also** - the other branches of this project (the table on [`main`](../../tree/main) compares all four):

- [`main`](../../tree/main): hand-rolled outbox, relay and inbox; RabbitMQ optional
- [`modulith`](../../tree/modulith): Spring Modulith's event registry replaces the hand-rolled outbox
- [`modulith-optional-rabbitmq`](../../tree/modulith-optional-rabbitmq): `modulith` with RabbitMQ optional (in-process by default)

The `modulith` branch has three Spring Modulith modules in one source tree. This branch turns each module into its own **Gradle subproject**, adds a **shared events library** that can be published to a Maven repository, and shows one module - `notification` - **extracted into its own service** without rewriting it.

```
events/                 shared contracts: plain Java records, ZERO dependencies. Publishable.
order/                  library: places orders, applies the stock result. Owns its tables.
inventory/              library: reserves stock. Owns its tables.
notification/           library: sends emails. Transport-agnostic core + an in-process adapter.
app/                    the monolith (Spring Boot): the modules above, assembled. Outbox = Modulith registry.
notification-service/   a second Spring Boot app: the notification module + a RabbitMQ adapter.
```

No module depends on another module. Each depends only on `events`.

**Adding a module?** Follow [the step-by-step guide](docs/adding-a-module.md): the contract, the Gradle wiring, the migration, the four test levels, and how to prove the architecture rules are enforcing it.

## How an order flows (stage 1)

```mermaid
sequenceDiagram
    participant C as Client
    participant O as order
    participant DB as Postgres
    participant I as inventory
    participant N as notification
    C->>O: POST /orders
    O->>DB: one transaction: INSERT orders + event_publication rows (OrderPlaced, one per listener)
    O-->>C: 202 Accepted
    Note over DB,N: afterwards, asynchronously, each listener in its own transaction
    DB->>I: OrderPlaced
    I->>DB: reserve stock + publish StockReserved (same transaction), mark completed
    DB->>N: OrderPlaced
    N->>N: send "received" email, mark completed
    DB->>O: StockReserved
    O->>DB: order CONFIRMED, mark completed
    DB->>N: StockReserved
    N->>N: send "confirmed" email, mark completed
```

The `event_publication` rows are the outbox. A row without a `completion_date` is an event whose listener has not succeeded yet.

## Before you start

- **Java 25** (the Gradle toolchain downloads it if you only have another JDK).
- **Docker or Podman**, for Testcontainers (zero-setup run, tests) or for `compose.yaml` (persistent run).
- Free local ports: `8080` (app), and for the persistent run `5432` (Postgres), `1025`/`8025` (Mailpit), `5672`/`15672` (RabbitMQ).
- `curl` and any SQL client (or `psql`) to poke at it.

## Try it (stage 1, about five minutes)

Start the app and its throwaway containers:

```bash
./gradlew :app:bootTestRun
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

You should see `202 Accepted`, a `Location: /orders/<id>` header and a body with `"status":"PLACED"`. The request returned *before* stock was reserved or any email was sent - that happens afterwards, through the events.

**2. Watch it complete.** `curl -s localhost:8080/orders/<id>` now shows `"status":"CONFIRMED"` (a second or so later).

**3. Look at the emails.** Open the Mailpit URL from the log: two messages to `you@example.com`, *"We received your order ..."* and *"Your order ... is confirmed"*.

**4. Look at the outbox.** Connect to Postgres with the URL, user and password from the log and run:

```sql
SELECT listener_id, event_type, completion_date FROM event_publication ORDER BY publication_date;
SELECT sku, available FROM stock;
```

You should see four rows in `event_publication`, all with a `completion_date`: `OrderPlaced` was delivered to the inventory and notification listeners, `StockReserved` to the order and notification listeners. `BOOK-1` shows `8`. **Every one of those rows was written in the same transaction as the order** - that is the whole pattern; the rows are the outbox, and `completion_date` is what the framework fills in once a listener succeeded.

**5. Try the other outcome.** Order 99 mugs (`"sku":"MUG-1","quantity":99`): the order ends up `REJECTED`, stock is untouched, and the email is *"... is backordered"*.

Everything vanishes when you stop the app (the containers are throwaway). For a setup that survives restarts - needed for the exercises below - use the persistent run:

```bash
docker compose up -d                                   # or: podman compose up -d
SPRING_PROFILES_ACTIVE=local ./gradlew :app:bootRun    # Mailpit UI: http://localhost:8025
```

## The graduation path

This branch is meant to be walked in order. Each stage adds one thing and changes one setting; the business code never changes.

| Stage | What runs | How | Needs |
|---|---|---|---|
| **1. Modular monolith, Spring events only** (default) | `app` alone. Events travel in-process through `ApplicationEventPublisher`, made durable by Modulith's event publication registry (the outbox). | `./gradlew :app:bootRun` | Postgres, SMTP |
| **2. Add RabbitMQ** | Same app; events are *also* externalised to the `domain.events` exchange. Listeners still run in-process. | `SPRING_PROFILES_ACTIVE=rabbitmq ./gradlew :app:bootRun` | + RabbitMQ |
| **3. Extract a service** | `notification-service` consumes from the broker; the monolith stops sending emails itself. | start `notification-service`, then set `notification.in-process.enabled=false` in the monolith | stage 2 (the broker is how the service gets its events) |

```mermaid
flowchart LR
    subgraph S1["Stage 1: modular monolith"]
        A1["app<br/>Spring events + event_publication"]
    end
    subgraph S2["Stage 2: + RabbitMQ"]
        A2["app<br/>same, also externalises events"] --> MQ[("RabbitMQ<br/>domain.events")]
    end
    subgraph S3["Stage 3: separate apps"]
        A3["app<br/>notification in-process OFF"] --> MQ3[("RabbitMQ")]
        MQ3 --> NS["notification-service"]
    end
    S1 -->|"rabbitmq profile"| S2 -->|"start notification-service,<br/>notification.in-process.enabled=false"| S3
```

Stage 3 *requires* stage 2: if the monolith is not publishing to RabbitMQ, the extracted service never hears about an order, and turning off the in-process listener would mean nobody sends emails.

**How "optional" works.** There is no probing for a broker and no feature flag in the code. By default `application.yaml` excludes Boot's `RabbitAutoConfiguration`, so no `RabbitTemplate` bean exists, and Modulith's externaliser is switched off. `MessagingConfiguration` (exchange, JSON converter, event routing) is an auto-configuration conditional on a `RabbitTemplate` bean: the `rabbitmq` profile lets Boot create one, and the rest follows. Supply your own `RabbitTemplate` and you get the same result.

## 1. The shared events library

`events` is the only thing modules (or services) share. It is **not** a domain model - just message shapes:

```java
public record OrderPlaced( UUID orderId, String customerEmail, List<Line> lines ) {
    public static final String ROUTING_KEY = "order.placed";
    ...
}
```

- **No dependencies** - not even Spring. The published POM is empty (CI fails the build if a `<dependency>` ever appears), so any service on any stack can use it.
- **Versioned independently** (`events/build.gradle`: `0.1.0`). Producers and consumers move to a new contract version when *they* are ready.
- **Publishable.** `events/build.gradle` has a `maven-publish` config (GitHub Packages as the example; Nexus/Artifactory work the same). Run the `publish-events` workflow, or `./gradlew :events:publish` with credentials. A service in another repo then depends on `com.example.outboxdemo:outbox-demo-events:0.1.0` instead of `project(':events')`.
- Broker routing (`@Externalized` on the records in the previous branch) moved out: it is **application** configuration, in `app/.../MessagingConfiguration`. The contract stays framework-free.

## 2. Each module models the data the way it needs to

The same business fact looks different to each module. Events are translated into the module's own types at its edge:

| Module | Its view of "an order" | Not included |
|---|---|---|
| `order` | `Order` (id, customer email, status, lines) | - |
| `inventory` | `ReservationRequest` (order id, SKU + quantity items) | customer, email |
| `notification` | `OrderNotification` (order id, recipient, kind of news) | lines, SKUs, stock |

So a change to `OrderPlaced` is absorbed at one mapping per module (`InventoryListener`, `OrderNotificationMapper`) instead of rippling through each domain. Each module also owns its **database migrations** (`db/changelog/<module>/` inside its own jar); `app` only lists them, and no module touches another's tables.

## 3. Extracting `notification`

What changes - and what does not:

| | In the monolith | As `notification-service` |
|---|---|---|
| Domain core (`NotificationService`, mapper, `OrderNotification`) | same code | **same code** |
| How events arrive | `InProcessNotificationListener` (`@ApplicationModuleListener`) | `AmqpEventListener` (`@RabbitListener`) - the only new class of substance |
| Event source | in-process, via the Modulith registry | RabbitMQ: the monolith already forwards events there (`EventExternalizationConfiguration`) |
| Database | monolith's | none |

The steps, in order:

1. Stage 2 first: with the `rabbitmq` profile the monolith externalizes `OrderPlaced`, `StockReserved` and `StockRejected` to the `domain.events` exchange.
2. Start `notification-service`: it declares its own queue, bound to those routing keys, and runs the same module.
3. In the monolith set `notification.in-process.enabled=false` (or remove `implementation project(':notification')`). Otherwise both would send an email.

`ExtractedNotificationTest` shows the monolith side (orders and stock reservation keep working, no emails sent from the monolith). `NotificationServiceTest` shows the service side: it boots with only RabbitMQ and an SMTP server - no database, no order or inventory code - and turns broker messages into emails.

**What you take on by splitting:** a network hop and its failure modes. Delivery is at-least-once, and `notification-service` has no database to de-duplicate in, so a redelivered message can send a second email. The manual-outbox branch (`main`) shows an inbox table for exactly this. Splitting is a trade, not an upgrade - the point is that the modular monolith lets you defer it until it is worth it.

Both the monolith and `notification-service` run with `spring.threads.virtual.enabled=true`: the work is mostly blocking I/O (JDBC, SMTP, RabbitMQ), which is what virtual threads are for. For a demo the effect is invisible, and real concurrency is still bounded by things like the database connection pool.

## Failure and retry: what the outbox is for

`FailureAndRetryTest` (in `app`) takes the mail server down while an order is placed:

1. **The business flow is unaffected.** The order is confirmed and stock is reserved; email was never part of that transaction.
2. **Nothing is lost.** The notification listener fails, and its two publications (order received, order confirmed) stay *incomplete* in `event_publication` (`completion_date IS NULL`).
3. **The retry.** When the mail server is back, outstanding publications are resubmitted - in production by `spring.modulith.events.republish-outstanding-events-on-restart` at the next start (or `IncompleteEventPublications` on demand, which the test calls). The emails go out and the rows complete.

```mermaid
sequenceDiagram
    participant DB as event_publication
    participant N as notification listener
    participant S as SMTP server
    DB->>N: OrderPlaced
    N->>S: send email
    S--xN: connection refused
    N--xDB: listener failed
    Note over DB: row stays incomplete (no completion_date) - the order is unaffected
    Note over S: the mail server comes back
    DB->>N: resubmit incomplete publications (on restart, or on demand)
    N->>S: send email (ok)
    N->>DB: mark completed
```

To see it by hand: run stage 1, stop the SMTP server (Mailpit), place an order, look at `SELECT listener_id, completion_date FROM event_publication;`, start the SMTP server and restart the app.

The limit is the at-least-once guarantee: if a first attempt half-succeeded before failing, the retry can repeat it (a second email). That is why consumers should be idempotent - see the inbox in `main`.

## Housekeeping: the outbox table grows

Every delivered event leaves a *completed* row in `event_publication`. Left alone the table grows without bound, and the queries that look for incomplete rows get slower. Two ways to deal with it:

- **Delete on a schedule** (what `app` does): `CompletedPublicationsCleanup` removes completed rows older than a retention period every night (`outbox.retention`, default `7d`; `outbox.cleanup-cron`). Keeping a week or so is useful for debugging ("was this event delivered?"). Incomplete rows are never touched - they are the work still to be done. `CompletedPublicationsCleanupTest` shows it.
- **Choose a completion mode** instead: `spring.modulith.events.completion-mode` is `update` (the default: mark the row completed), `delete` (remove it as soon as it completes - smallest table, no history) or `archive` (move it to `event_publication_archive`, which then needs its own cleanup).

Pick a retention that matches how long you would want to answer "what happened to order X?"; 7 days is a placeholder.

## Observability: is the outbox keeping up?

A failing listener does not make requests fail - the order is accepted and the event simply waits. So the backlog has to be observed explicitly. `OutboxMetrics` (in `app`) publishes two gauges over Modulith's `event_publication` table, read at scrape time:

| Metric | Meaning |
|---|---|
| `outbox.messages.pending` | incomplete publications (a listener has not succeeded yet); rises with load or failures, falls back |
| `outbox.oldest.pending.age` (seconds) | how long the oldest has waited - **the one to alert on** |

A healthy system keeps the age near zero; a dead mail server, a failing listener or a stuck relay makes it grow without bound. Look at it with `GET /actuator/metrics/outbox.oldest.pending.age`, or scrape it with Prometheus (add `micrometer-registry-prometheus` and expose `prometheus`), where it appears as `outbox_oldest_pending_age_seconds`:

```yaml
- alert: OutboxStuck
  expr: outbox_oldest_pending_age_seconds > 60   # placeholder: longer than any retry blip
  for: 5m
```

Alert on *age*, not on *count*: a large count during a traffic burst is normal, an old message never is. `OutboxMetricsTest` shows the gauges following the failure/retry scenario above: 2 stuck while the mail server is down, 0 after the retry.

## Break it: four exercises

The fastest way to understand a guarantee is to remove it. Use the persistent run (`docker compose up -d`, `SPRING_PROFILES_ACTIVE=local ./gradlew :app:bootRun`). **Predict the result before you try it.**

**1. The mail server dies.** Stop Mailpit (`docker compose stop mailpit`), place an order, then run the `event_publication` query from "Try it".
*Expected:* the order still becomes `CONFIRMED` and stock is reserved - email is not part of the order. Two rows (the notification deliveries) have no `completion_date`, and the log shows the failed SMTP attempts. Now `docker compose start mailpit` and **restart the app**: the incomplete rows are redelivered, both emails arrive and the rows complete. (`FailureAndRetryTest` automates this.)

**2. Take away the retry.** Set `spring.modulith.events.republish-outstanding-events-on-restart` to `false` (command line: `./gradlew :app:bootRun --args='--spring.modulith.events.republish-outstanding-events-on-restart=false'`) and repeat exercise 1.
*Expected:* after the restart the two rows stay incomplete forever and no email ever arrives. The registry *remembers* what was not delivered; this setting (or calling `IncompleteEventPublications` yourself) is what acts on it. Recording without retrying is not a guarantee.

**3. Extract without the broker.** Stop the app and restart it with the extraction switch but without RabbitMQ: `./gradlew :app:bootRun --args='--notification.in-process.enabled=false'`, then place an order.
*Expected:* the order is confirmed but **no email is ever sent** - the monolith stopped sending them, and nothing carries the events to a `notification-service`. This is why stage 3 requires stage 2. Now do it properly (`docker compose --profile rabbitmq up -d`, then `SPRING_PROFILES_ACTIVE=local,rabbitmq ./gradlew :app:bootRun --args='--notification.in-process.enabled=false'` and `./gradlew :notification-service:bootRun` in another terminal): the email comes from the other process.

**4. Break the architecture.** Make `OrderRepository` (or `InventoryListener`) `public` and run `./gradlew :app:test --tests '*ArchitectureTest'`.
*Expected:* the build fails in about a second, without starting Spring or a container, and ArchUnit names the rule and the exact class. Revert. Whatever is public is a promise to other modules; the rule keeps you from making one by accident.

## When not to use this

An outbox is a cost: an extra table, a way to retry and watch it, at-least-once delivery that forces every consumer to be idempotent, and housekeeping. It is worth it when losing or duplicating an event is expensive. Think twice when:

- **Nothing outside your database needs to hear about the change.** If a single transaction covers everything, you do not have the dual-write problem.
- **Losing an occasional event is acceptable** (a best-effort analytics ping, a cache that also expires on its own).
- **You can publish *from the database*.** Change-data-capture (for example Debezium reading the write-ahead log) gives the same guarantee without polling, at the price of more infrastructure.
- **The event rate is very high.** One row per event plus polling becomes the bottleneck.
- **You cannot make consumers idempotent.** Fix that first.

And the split itself: **do not extract a module** (stage 3) until it earns it - independent scaling, a different team, a different release cadence, or a different failure profile. A modular monolith with an outbox already gives you the boundaries; a network hop gives you new failure modes.

## Glossary

- **Dual write** - writing to two systems (database and broker) with no shared transaction; a crash between them leaves them inconsistent.
- **Transactional outbox** - an event record written in the same transaction as the state change; a separate step delivers it. Here: Modulith's `event_publication` table.
- **Externalising** - forwarding an in-process event to a broker (stage 2).
- **At-least-once delivery** - every event arrives, possibly more than once.
- **Idempotent consumer / inbox** - a consumer that remembers what it has handled, so a repeat is harmless. See the inbox in `main`.
- **Change-data-capture (CDC)** - reading the database's own change log to publish events.
- **Modular monolith** - one deployable with enforced module boundaries (checked here by `ModularityTests` and by Gradle sub-modules).

## Architecture rules (ArchUnit)

`ArchitectureTest` (in `app`, where the modules meet on one classpath) turns the module design into rules that fail the build. It needs no Spring context or containers and runs in about a second.

Three tools, three jobs: **Gradle** already refuses code that imports another module or an undeclared library (a compile error), **Spring Modulith** (`ModularityTests`) verifies the module graph, and **ArchUnit** (which Modulith uses internally) adds what neither can say:

| Rule | What it protects |
|---|---|
| The `events` library depends on nothing but `java..` | the published contract stays dependency-free |
| Modules do not depend on each other, nor on the application | independence; the same fact Gradle and Modulith enforce, written as a rule |
| Repositories, controllers and listeners are not public; `inventory` has no public types | a module's surface is what you meant to expose, nothing more |
| In `notification`, nothing but the `*Listener` knows how events arrive | **the extraction story**: the core moved unchanged to `notification-service` because only the listener is transport-specific |
| No field injection | constructor injection only |

To add your own rules for a new module, see [Adding a new module](docs/adding-a-module.md#7-enforce-the-architecture). ArchUnit has `layeredArchitecture()` and `onionArchitecture()` (no dedicated hexagonal rule); this branch has no ports-and-adapters layering to enforce, so its rules are about module boundaries. For the hexagonal rule set see [`main`](../../tree/main#architecture-rules-archunit).

## Dependency scanning

- **OWASP dependency-check** (`./gradlew dependencyCheckAggregate`, all modules at once, report in `build/reports/dependency-check-report.html`) compares the resolved dependencies with the National Vulnerability Database and fails on CVSS 7.0 or above (a placeholder - choose your team's severity). Reviewed findings go in `config/dependency-check-suppressions.xml`, each with a reason, an owner and an expiry date. It is not part of `./gradlew build` because it downloads a large database; CI runs it weekly, on demand, and when a `build.gradle` changes (`.github/workflows/security.yml`). Add a free [NVD API key](https://nvd.nist.gov/developers/request-an-api-key) as the repository secret `NVD_API_KEY`; without it the workflow skips the scan with a notice (the plugin cannot run without a key).
- **Dependabot** (`.github/dependabot.yml`) opens weekly pull requests for newer dependency and GitHub Actions versions. Dependabot says "a newer version exists"; dependency-check says "the version you use is vulnerable".

## Running it

```bash
./gradlew build                       # all modules, all tests (needs Docker or Podman for Testcontainers)
./gradlew :app:bootTestRun            # stage 1 against throwaway containers (Postgres, Mailpit); see "Try it"
./gradlew :app:bootTestRun --args='--spring.profiles.active=rabbitmq'   # stage 2: + RabbitMQ
./gradlew :events:publishToMavenLocal # the shared library, to ~/.m2
```

## Tests (each one is a lesson)

Every module carries its own tests and can run them alone - `./gradlew :inventory:test` - which proves the module stands on its own:

| Module | Unit tests (no containers) | Testcontainers test |
|---|---|---|
| `events` | `EventContractTest` - routing keys are a public contract | - |
| `order` | `OrderManagementTest`, `StockResultListenerTest` | `OrderRepositoryTest` - Postgres, schema from the module's own migration |
| `inventory` | `InventoryServiceTest`, `InventoryListenerTest` (shared event -> `ReservationRequest` -> shared event) | `StockRepositoryTest` - Postgres, schema from the module's own migration |
| `notification` | `OrderNotificationMapperTest`, `NotificationServiceTest`, `InProcessNotificationListenerTest` (the extraction switch) | `NotificationServiceSmtpTest` - Mailpit |
| `notification-service` | `AmqpEventListenerTest` - the only new code the extraction needed | `NotificationServiceTest` - RabbitMQ + Mailpit |

Coverage (JaCoCo): every module writes its own report to `<module>/build/reports/jacoco/test/html/index.html`, and `./gradlew test jacocoAggregateReport` combines them into `build/reports/jacoco/jacocoAggregateReport/html/index.html`. A module's own report shows what its *own* tests cover; the aggregate shows what the whole suite covers. CI prints the totals in the job summary, uploads the reports and runs `jacocoAggregateVerification`, which fails if combined line coverage is below a minimum. The value in the root `build.gradle` (50%) is a **placeholder** - choose the threshold your team will defend (80-85% is a common start) and raise it over time, or try one without editing: `./gradlew test jacocoAggregateVerification -PcoverageMinimum=0.85`.

The `app` tests below exercise the modules together:

| Module | Test | Shows |
|---|---|---|
| `app` | `ArchitectureTest` | the module design as rules: public surface, events contract, notification core vs transport |
| `app` | `ModularityTests` | no module cycles / internals leaks across Gradle modules; generated C4 docs |
| `app` | `EventPublicationTest` | order + event commit/roll back together (Modulith's registry) |
| `app` | `OrderFlowTest` | stage 1: end to end through Postgres and an SMTP server, no broker |
| `app` | `InProcessModeTest` | stage 1: no `RabbitTemplate`, nothing that depends on one |
| `app` | `MessagingConfigurationTest` | the condition itself (`ApplicationContextRunner`, no containers) |
| `app` | `RabbitModeTest`, `RabbitOrderFlowTest` | stage 2: the same flow with the broker also in the loop (`rabbitmq` profile) |
| `app` | `FailureAndRetryTest` | the outbox's purpose: mail server down, nothing lost, delivered on retry |
| `app` | `OutboxMetricsTest` | observability: backlog gauges grow while delivery fails, drain after retry |
| `app` | `CompletedPublicationsCleanupTest` | housekeeping: completed rows deleted after the retention period |
| `app` | `ExternalizationTest` | stage 2: events reach RabbitMQ |
| `app` | `ExtractedNotificationTest` | stage 3, monolith side: notification handed off (needs the broker) |
| `notification-service` | `NotificationServiceTest` | the extracted module, on its own |
