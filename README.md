# outbox-demo (`modulith-optional-rabbitmq` branch)

`modulith` with **RabbitMQ made optional**: events are delivered in-process by default and also externalized to RabbitMQ when the `rabbitmq` profile is active. Diff this branch against [`modulith`](../../compare/modulith...modulith-optional-rabbitmq) to see exactly what that takes.

**See also** - the other branches of this project (the table on [`main`](../../tree/main) compares all four):

- [`main`](../../tree/main): hand-rolled outbox, relay and inbox; RabbitMQ optional
- [`modulith`](../../tree/modulith): Spring Modulith's event registry replaces the hand-rolled outbox
- [`modulith-gradle-modules`](../../tree/modulith-gradle-modules): `modulith` split into Gradle modules, `notification` extracted into its own service

| | `main` (manual outbox, hexagonal) | `modulith` |
|---|---|---|
| Outbox table + writer | `outbox_message`, `RecordOutboxMessageService` (`Propagation.MANDATORY`) | Modulith's `event_publication` table (the *event publication registry*) |
| Publishing | a use case + port + adapter per event | `ApplicationEventPublisher.publishEvent(...)` |
| Relay to the broker | `OutboxRelay` (`SKIP LOCKED`, publisher confirms) | built in; `@Externalized("exchange::key")` forwards to RabbitMQ |
| Consumers | RabbitMQ listeners + `InboxGuard` | `@ApplicationModuleListener` (in-process, async, own transaction) |
| Idempotency | `processed_message` inbox | not included: delivery is still at-least-once, so listeners should be idempotent |
| Structure | ports & adapters per module | one package per module, plain classes |
| Boundaries | by convention | verified by `ApplicationModules.verify()` |

## The modules

```
events/        the shared "published language": OrderPlaced, StockReserved, StockRejected
order/         places orders, applies the stock result
inventory/     reserves stock, publishes the outcome
notification/  sends the emails (the new "listener module")
```

Why an `events` module? `order` listens to inventory's events and `inventory` listens to order's. If each event lived with its publisher, the modules would form a cycle, which `verify()` rejects. See `events/package-info.java`.

## How the guarantee is kept

1. `OrderManagement.place` is `@Transactional`: it inserts the order and calls `publishEvent(OrderPlaced)`.
2. Modulith writes one `event_publication` row per interested listener **in that same transaction**.
3. After commit, each `@ApplicationModuleListener` runs asynchronously in its own transaction. When it returns normally the row gets a `completion_date`.
4. If it throws, or the app dies, the row stays incomplete and is re-delivered (`republish-outstanding-events-on-restart`).

`InventoryListener` is both a listener and a publisher: its stock update and the `StockReserved`/`StockRejected` event commit together.

## RabbitMQ is optional

By default there is no RabbitMQ at all: events travel in-process through Spring's `ApplicationEventPublisher` and Modulith's event publication registry, and you need nothing but Postgres (and an SMTP server). Run with the `rabbitmq` profile and events marked `@Externalized` are *also* forwarded to the `domain.events` exchange:

```bash
SPRING_PROFILES_ACTIVE=rabbitmq ./gradlew bootRun        # needs a RabbitMQ (spring.rabbitmq.*)
./gradlew bootTestRun --args='--spring.profiles.active=rabbitmq'   # RabbitMQ in a Testcontainers container
```

How it works - purely conditionals, nothing probes a broker:

- `application.yaml` excludes Boot's `RabbitAutoConfiguration` (and turns Modulith's externalization off) unless the `rabbitmq` profile is active. No profile, no `RabbitTemplate` bean.
- `EventsRabbitAutoConfiguration` (exchange + JSON converter) is `@ConditionalOnBean(RabbitTemplate.class)`. It is a registered *auto-configuration*, ordered after Boot's Rabbit configuration, because `@ConditionalOnBean` is only reliable there.
- Listeners and publishers never mention RabbitMQ; only `@Externalized` on the events asks for it, and that annotation is simply inert when externalization is off.

Tests mirror this: `InProcessModeTest` and the other tests start only Postgres and Mailpit; `RabbitModeTest`, `RabbitOrderFlowTest` (the same scenarios as `OrderFlowTest`, now with the broker) and `ExternalizationTest` activate the `rabbitmq` profile, which also starts a RabbitMQ container (`RabbitContainerConfiguration`). `EventsRabbitAutoConfigurationTest` checks the condition itself with no containers.

## Running an outbox: the operational lessons

This branch focuses on how the pattern works. Further lessons about *running* and structuring one are taught on other branches, so they are not repeated here:

- **Failure and retry** - the mail server is down, nothing is lost, delivery happens on retry: [`modulith-gradle-modules`](../../tree/modulith-gradle-modules#failure-and-retry-what-the-outbox-is-for) (Modulith's registry) and [`main`](../../tree/main#failure-and-retry) (hand-rolled relay and inbox).
- **Housekeeping** - the outbox table grows, so completed rows need a retention period: [`modulith-gradle-modules`](../../tree/modulith-gradle-modules#housekeeping-the-outbox-table-grows) and [`main`](../../tree/main#housekeeping-both-tables-grow).
- **Observability** - alert on the age of the oldest pending message, not on the count: [`modulith-gradle-modules`](../../tree/modulith-gradle-modules#observability-is-the-outbox-keeping-up) and [`main`](../../tree/main#observability-is-the-outbox-keeping-up).
- **Architecture rules** - the layout enforced by tests (ArchUnit): [`main`](../../tree/main#architecture-rules-archunit) (hexagonal ports and adapters) and [`modulith-gradle-modules`](../../tree/modulith-gradle-modules#architecture-rules-archunit) (module boundaries; Spring Modulith's own `ModularityTests` here already covers the module graph).

## Tests (each one is a lesson)

**Unit tests** (milliseconds, no Spring context, no containers): `OrderManagementTest`, `StockResultListenerTest`, `InventoryListenerTest`, `OrderEmailListenerTest` and `ExternalizedEventsTest` (pins each event's exchange and routing key). Repositories and the event bus are replaced by tiny fakes.

**Repository / adapter tests** (Testcontainers): `OrderRepositoryTest` and `StockRepositoryTest` against real Postgres with the Liquibase schema, `OrderEmailListenerSmtpTest` against Mailpit.

## Dependency scanning

- **OWASP dependency-check** (`./gradlew dependencyCheckAnalyze`, report in `build/reports/dependency-check-report.html`) compares the resolved dependencies with the National Vulnerability Database and fails on CVSS 7.0 or above (a placeholder - choose your team's severity). Reviewed findings go in `config/dependency-check-suppressions.xml`, each with a reason, an owner and an expiry date. It is not part of `./gradlew build` because it downloads a large database; CI runs it weekly, on demand, and when a `build.gradle` changes (`.github/workflows/security.yml`). Add a free [NVD API key](https://nvd.nist.gov/developers/request-an-api-key) as the repository secret `NVD_API_KEY`; without it the workflow skips the scan with a notice (the plugin cannot run without a key).
- **Dependabot** (`.github/dependabot.yml`) opens weekly pull requests for newer dependency and GitHub Actions versions. Dependabot says "a newer version exists"; dependency-check says "the version you use is vulnerable".

Every `./gradlew test` also writes a JaCoCo coverage report to `build/reports/jacoco/test/html/index.html`; CI shows the totals in the job summary and uploads the full report as an artifact. `./gradlew build` also fails if line coverage drops below a minimum; the value in `build.gradle` (50%) is a **placeholder** - choose the threshold your team will defend (80-85% is a common start) and raise it over time, or try one without editing: `./gradlew build -PcoverageMinimum=0.85`.

**Module and integration tests:**

- `ModularityTests` - no module cycles, no reaching into another module's internals; writes C4/PlantUML docs to `build/spring-modulith-docs`.
- `EventPublicationTest` - order and event row commit/roll back together; rows complete after listeners run.
- `OrderFlowTest` - end to end through Postgres, RabbitMQ and an SMTP server (Mailpit).
- `ExternalizationTest` - `@Externalized` events arrive on a RabbitMQ queue.

```bash
./gradlew test
./gradlew bootTestRun     # run the app against throwaway containers
```
