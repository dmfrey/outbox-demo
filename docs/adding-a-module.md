# Adding a new module

This is the recipe for adding a module to the modular monolith on this branch, and for proving that it respects the architecture. The running example is a **`shipping`** module: it reacts to `StockReserved` and announces a `ShipmentCreated`. It is an illustration; it is not in the repository.

Three things are enforced for you, so most of the recipe is about *not breaking them*:

| Layer | Catches | When |
|---|---|---|
| **Gradle** | importing another module's code, or a library you did not declare (compile error) | `./gradlew :shipping:compileJava` |
| **Spring Modulith** (`ModularityTests`) | cycles between modules, reaching into another module's internals | `./gradlew :app:test --tests '*ModularityTests'` |
| **ArchUnit** (`ArchitectureTest`) | who may be public, what the `events` contract may depend on, who knows the transport | `./gradlew :app:test --tests '*ArchitectureTest'` |

None of these needs a container except the persistence tests, and none needs editing when a module is added: `ArchitectureTest` discovers modules from the packages (every direct sub-package of `com.example.outboxdemo` except `events`), and `ModularityTests` does the same through Modulith.

## 0. Decide that it is a module

A module owns **its data and its behaviour** and talks to the others **only through events**. If your new code needs to call `OrderManagement` directly, or read the `orders` table, it either belongs in `order`, or the conversation should become an event. Two modules that need each other are one module.

## 1. Define the contract in `events`

The shared library is the only thing modules have in common, so start there.

```java
// events/src/main/java/com/example/outboxdemo/events/ShipmentCreated.java
public record ShipmentCreated( UUID orderId, String trackingNumber ) {

    public static final String ROUTING_KEY = "shipping.shipment-created";

}
```

- Plain Java records only. No annotations from any framework: `ArchitectureTest.theEventsLibraryDependsOnNothingButJava` fails the build if the library ever depends on anything but `java..`.
- Carry what consumers need, so they never call back (that is why `StockReserved` carries the customer email).
- The routing key is a public contract. Add it to `EventContractTest` (value and uniqueness), so changing it is a conscious decision.

## 2. Create the Gradle module

```groovy
// settings.gradle
include 'shipping'
```

```groovy
// shipping/build.gradle  (copy inventory/build.gradle: the root build already adds Java, JaCoCo, Spring and Modulith version management)
dependencies {
	implementation project(':events')          // the ONLY project dependency a module may have

	implementation 'org.springframework.boot:spring-boot-starter-jdbc'
	implementation 'org.springframework.modulith:spring-modulith-events-api'

	testImplementation 'org.testcontainers:testcontainers-junit-jupiter'
	testImplementation 'org.testcontainers:testcontainers-postgresql'
	testRuntimeOnly 'org.postgresql:postgresql'
}
```

Assemble it into the monolith:

```groovy
// app/build.gradle
implementation project(':shipping')
```

Its code goes in `shipping/src/main/java/com/example/outboxdemo/shipping/`. **The package must be a direct child of `com.example.outboxdemo`**: that is how Modulith, ArchUnit and component scanning find it. Because the module is a library, `app` never lists its classes anywhere.

You get these for free: unit tests under `./gradlew :shipping:test`, a per-module JaCoCo report, inclusion in `jacocoAggregateReport` / `jacocoAggregateVerification`, and inclusion in the OWASP scan.

## 3. Write the module (package-private by default)

The convention in this repo: **a class is package-private unless something outside the module needs it.** The listener is the module's edge; the service is its core.

```java
// The edge: translates shared events to and from shipping's own types.
@Component
class ShippingListener {

    private final ShippingService shipping;
    private final ApplicationEventPublisher events;

    ShippingListener( ShippingService shipping, ApplicationEventPublisher events ) {
        this.shipping = shipping;
        this.events = events;
    }

    @ApplicationModuleListener            // own transaction: the shipment row and the outcome event commit together
    void on( StockReserved event ) {
        var shipment = shipping.createShipment( event.orderId() );
        events.publishEvent( new ShipmentCreated( shipment.orderId(), shipment.trackingNumber() ) );
    }

}
```

- Publish with `ApplicationEventPublisher`: inside the listener's transaction, so the event is stored in Modulith's event publication registry (the outbox) with the data it describes.
- Model the data the way *shipping* needs it (README section 2). Do not reuse another module's types: you cannot, and that is the point.
- Constructor injection only (`ArchitectureTest.dependenciesAreInjectedThroughConstructors`).
- Keep the core free of the transport: only `*Listener` classes know how events arrive. This is what lets a module be extracted later (README section 3), and `ArchitectureTest.theNotificationCoreDoesNotKnowHowEventsArrive` shows the rule for `notification`; copy it for your module if you intend to extract it.

## 4. Give it its own migration

```
shipping/src/main/resources/db/changelog/shipping/001-shipments.sql
```

```sql
--liquibase formatted sql

--changeset shipping:001-shipments
CREATE TABLE shipment (
    order_id        UUID PRIMARY KEY,   -- a plain value, NOT a foreign key into the orders table
    tracking_number VARCHAR(50) NOT NULL
);
```

Then list it in the application's master changelog; each module ships its own file inside its jar, the app only includes it:

```yaml
# app/src/main/resources/db/changelog/db.changelog-master.yaml
  - include:
      file: db/changelog/shipping/001-shipments.sql
```

Rules of thumb: no foreign keys to another module's tables, no reading another module's tables, and prefix your own tables if names might collide.

## 5. Route the event (only if it should leave the monolith)

Events are externalised to RabbitMQ only when the `rabbitmq` profile is active, and the routing is declared in code, in `MessagingConfiguration.eventExternalization()`. Add a line so your key is the contract's key:

```java
.route( ShipmentCreated.class, e -> RoutingTarget.forTarget( EXCHANGE ).andKey( ShipmentCreated.ROUTING_KEY ) )
```

Skip this for an event that only travels in-process.

## 6. Test it at four levels

Start at the bottom; each level is cheaper and faster than the next.

| Level | Example | Needs | Command |
|---|---|---|---|
| **Contract** | `EventContractTest` for the routing key | nothing | `./gradlew :events:test` |
| **Unit** | `ShippingServiceTest`, `ShippingListenerTest` (a fake service, a lambda for the publisher: see `InventoryListenerTest`) | nothing | `./gradlew :shipping:test` |
| **Persistence** | `ShipmentRepositoryTest`: real PostgreSQL, schema from *the module's own* migration (see `OrderRepositoryTest`) | a container runtime | `./gradlew :shipping:test` |
| **Whole application** | one flow test in `app`, extending `AbstractIntegrationTest` (see `OrderFlowTest`): place an order, await the `shipment` row | containers | `./gradlew :app:test` |

The persistence test is what proves the module stands alone: it runs with no Spring context, no other module, no app. If you cannot write it that way, the module has a hidden dependency.

Because the listener is package-private, its test sits in the same package (`shipping/src/test/java/.../shipping/`). That is the intended way in.

## 7. Enforce the architecture

Run these after every change. Together they take seconds, and none needs a container (apart from Spring context start-up for Modulith's verification, which is light):

```bash
./gradlew :app:test --tests '*ArchitectureTest' --tests '*ModularityTests'
```

With `shipping` added, these rules already apply to it with no edit:

- it does not depend on any other module, or on the application;
- it does not depend on the application package that assembles it;
- repositories, controllers and listeners are not public;
- no field injection;
- the `events` library still depends on nothing but `java..`.

**Rules specific to your module** go in `ArchitectureTest`, next to the ones for `inventory` and `notification`. Two worth copying:

```java
@Test
void shippingExposesNoTypesAtAll() {
    // It is reached only through the events it listens to and publishes.
    classes().that().resideInAPackage( BASE + ".shipping" ).and().areTopLevelClasses()
            .should().notBePublic()
            .check( production );
}

@Test
void theShippingCoreDoesNotKnowHowEventsArrive() {
    noClasses().that().resideInAPackage( BASE + ".shipping" ).and().haveSimpleNameNotEndingWith( "Listener" )
            .should().dependOnClassesThat().haveSimpleNameEndingWith( "Listener" )
            .check( production );
}
```

### Prove that the rules bite

A rule you have never seen fail is a rule you do not know works. After adding a module, break each guard once on purpose, then revert:

| Make this change | Expected failure |
|---|---|
| In `shipping`, `import com.example.outboxdemo.order.Order;` | `:shipping:compileJava` fails: there is no project dependency on `order` |
| Add `implementation project(':order')` to `shipping/build.gradle` to make that compile | `ArchitectureTest.modulesDoNotKnowEachOther` fails. Gradle and Modulith would both accept this (a public type of another module is a legal dependency to them), which is exactly the gap ArchUnit fills |
| Make `ShippingListener` `public` | `ArchitectureTest.repositoriesControllersAndListenersAreModuleInternals` |
| Put a `@Autowired` field in a service | `ArchitectureTest.dependenciesAreInjectedThroughConstructors` |
| Add a framework dependency to `events/build.gradle` and use it in a record (also fails the CI check that the published POM stays dependency-free) | `ArchitectureTest.theEventsLibraryDependsOnNothingButJava` |
| Change `ShipmentCreated.ROUTING_KEY` | `EventContractTest` fails until you update it deliberately |

### Why three tools?

They overlap on purpose, and each fails differently. **Gradle** fails fastest (at compile time) but only knows project dependencies. **Modulith** understands the module graph (cycles, internals) but not your team's conventions. **ArchUnit** can express any rule about packages, names, visibility and annotations, but only runs against classes that are on the test classpath, which is why it lives in `app`, where all the modules meet. Keep the rules as tests, not as documents: they run on every build, in CI, and they are the only kind of architecture documentation that cannot go stale.

## 8. Checklist

- [ ] Event records and routing keys in `events`; `EventContractTest` updated
- [ ] `include 'shipping'` in `settings.gradle`; `shipping/build.gradle` depends only on `:events`
- [ ] `implementation project(':shipping')` in `app/build.gradle`
- [ ] Package is a direct child of `com.example.outboxdemo`; everything package-private except what must be public
- [ ] Migration in the module; included from `db.changelog-master.yaml`; no cross-module foreign keys
- [ ] Route added in `MessagingConfiguration` if the event should leave the monolith
- [ ] Unit, persistence and one whole-application test
- [ ] Rules for the module added to `ArchitectureTest`; each guard seen to fail once
- [ ] `./gradlew build` is green; `./gradlew jacocoAggregateVerification` still passes
