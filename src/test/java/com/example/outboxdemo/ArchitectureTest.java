package com.example.outboxdemo;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.stereotype.Service;

import java.util.List;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.onionArchitecture;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/**
 * The architecture, as executable rules. The conventions that used to live only in a document ("input adapters
 * are thin", "the domain knows no framework") now fail the build when someone breaks them.
 *
 * <p>No Spring context, no containers: ArchUnit reads the compiled classes, so this runs in about a second.
 *
 * <p>Layout it enforces: {@code <feature>.adapter.in|out.<type>}, {@code <feature>.application.domain.model|service},
 * {@code <feature>.application.port.in|out}. ArchUnit ships {@code layeredArchitecture()} and {@code
 * onionArchitecture()} but no dedicated hexagonal rule; the onion rule is the same inward-dependency idea, and
 * the in/out distinction that is specific to hexagonal is added by the custom rules below.
 */
class ArchitectureTest {

    private static final String BASE = "com.example.outboxdemo";
    private static final List<String> FEATURES = List.of( "order", "inventory", "notification" );

    static JavaClasses production;

    @BeforeAll
    static void importProductionClasses() {
        production = new ClassFileImporter().withImportOption( new ImportOption.DoNotIncludeTests() ).importPackages( BASE );
    }

    // ---- the shape of the whole: dependencies point inward ----------------------------------------------------

    @Test
    void dependenciesPointInwardAndAdaptersDoNotKnowEachOther() {
        onionArchitecture()
                .domainModels( "..application.domain.model.." )
                // In hexagonal terms the ports are the application's boundary, so they sit in the same ring as the
                // use-case implementations: the services implement and call them, adapters use them.
                .domainServices( "..application.domain.service..", "..application.port.." )
                .withOptionalLayers( true )
                .adapter( "endpoint", "..adapter.in.endpoint.." )
                .adapter( "inbound messaging", "..adapter.in.messaging.." )
                .adapter( "scheduling", "..adapter.in.scheduling.." )
                .adapter( "metrics", "..adapter.in.metrics.." )
                .adapter( "persistence", "..adapter.out.persistence.." )
                .adapter( "outbox writing", "..adapter.out.outbox.." )
                .adapter( "email", "..adapter.out.email.." )
                .adapter( "outbound messaging", "..adapter.out.messaging.." )
                .adapter( "in-process publishing", "..adapter.out.inprocess.." )
                // The one tolerated adapter-to-adapter reference, and only as ordering metadata: the in-process
                // fallback auto-configuration is declared `after` the RabbitMQ one, so that it can back off when the
                // RabbitMQ publisher exists. It is not a call; no behaviour couples the two transports.
                .ignoreDependency( BASE + ".outbox.adapter.out.inprocess.OutboxInProcessAutoConfiguration",
                        BASE + ".outbox.adapter.out.messaging.OutboxRabbitAutoConfiguration" )
                .check( production );
    }

    // ---- the domain ------------------------------------------------------------------------------------------

    @Test
    void domainModelsAreFrameworkFree() {
        classes().that().resideInAPackage( "..application.domain.model.." )
                .should().onlyDependOnClassesThat().resideInAnyPackage( "java..", "..application.domain.model.." )
                .check( production );
    }

    /**
     * Deliberate, visible exceptions: services may use Spring's stereotype and transaction API (a use case is a
     * transaction boundary) and Jackson (the outbox payload is JSON). Everything that talks to the outside world -
     * web, JDBC, AMQP, mail, scheduling - is an adapter's job.
     */
    @Test
    void domainDoesNotTouchTransportOrPersistenceTechnology() {
        noClasses().that().resideInAPackage( "..application.domain.." )
                .should().dependOnClassesThat().resideInAnyPackage(
                        "..adapter..",
                        "org.springframework.web..", "org.springframework.http..",
                        "org.springframework.jdbc..", "javax.sql..", "java.sql..",
                        "org.springframework.amqp..", "org.springframework.mail..", "jakarta.mail..",
                        "org.springframework.scheduling..", "org.springframework.beans.factory.annotation.." )
                .check( production );
    }

    // ---- ports and services: the conventions -----------------------------------------------------------------

    @Test
    void inputPortsAreUseCaseInterfaces() {
        classes().that().resideInAPackage( "..application.port.in.." ).and().areTopLevelClasses()
                .should().beInterfaces().andShould().haveSimpleNameEndingWith( "UseCase" )
                .check( production );
    }

    @Test
    void outputPortsArePortInterfaces() {
        classes().that().resideInAPackage( "..application.port.out.." ).and().areTopLevelClasses()
                .should().beInterfaces().andShould().haveSimpleNameEndingWith( "Port" )
                .check( production );
    }

    @Test
    void servicesImplementAUseCase() {
        // Top-level only: the compiler adds synthetic helper classes (such as the one behind a switch) beside a service.
        classes().that().resideInAPackage( "..application.domain.service.." ).and().areTopLevelClasses()
                .should().beAnnotatedWith( Service.class ).andShould().haveSimpleNameEndingWith( "Service" )
                .andShould().implement( resideInAPackage( "..application.port.in.." ) )
                .check( production );
    }

    // ---- adapters: thin, and facing the right way ------------------------------------------------------------

    @Test
    void inputAdaptersOnlyCallUseCases() {
        noClasses().that().resideInAPackage( "..adapter.in.." )
                .should().dependOnClassesThat().resideInAnyPackage( "..application.port.out..", "..application.domain.service..", "..adapter.out.." )
                .check( production );
    }

    @Test
    void outputAdaptersImplementPortsAndNeverCallInward() {
        // Output adapters implement an output port. They do not call use cases or services of their own feature.
        noClasses().that().resideInAnyPackage( "..adapter.out.persistence..", "..adapter.out.email..", "..adapter.out.messaging..", "..adapter.out.inprocess.." )
                .should().dependOnClassesThat().resideInAnyPackage( "..application.port.in..", "..application.domain.service.." )
                .check( production );

        // The one bridge between features: an `outbox` adapter records the feature's event by calling the OUTBOX
        // feature's input port (RecordOutboxMessageUseCase). It still never reaches into a service.
        noClasses().that().resideInAPackage( "..adapter.out.outbox.." )
                .should().dependOnClassesThat().resideInAnyPackage( "..application.domain.service.." )
                .check( production );
    }

    // ---- features: independent, talking only through the outbox ---------------------------------------------------

    @Test
    void featuresDoNotKnowEachOther() {
        for ( var feature : FEATURES ) {
            var others = FEATURES.stream().filter( f -> !f.equals( feature ) ).map( f -> BASE + "." + f + ".." ).toArray( String[]::new );
            noClasses().that().resideInAPackage( BASE + "." + feature + ".." )
                    .should().dependOnClassesThat().resideInAnyPackage( others )
                    .as( "the " + feature + " feature does not depend on the other features" )
                    .check( production );
        }
    }

    @Test
    void featuresReachTheOutboxOnlyThroughItsPublicSurface() {
        // Allowed: the input ports, the inbox (InboxGuard), the relayed-message event and the queue configuration.
        // Not allowed: the outbox's services, adapters and output ports.
        noClasses().that().resideInAnyPackage( FEATURES.stream().map( f -> BASE + "." + f + ".." ).toArray( String[]::new ) )
                .should().dependOnClassesThat( describe( "are internals of the outbox feature", ( JavaClass c ) ->
                        c.getPackageName().startsWith( BASE + ".outbox.adapter" )
                                || c.getPackageName().startsWith( BASE + ".outbox.application.domain.service" )
                                || c.getPackageName().startsWith( BASE + ".outbox.application.port.out" ) ) )
                .check( production );
    }

    @Test
    void theOutboxKnowsNothingAboutItsClients() {
        noClasses().that().resideInAPackage( BASE + ".outbox.." )
                .should().dependOnClassesThat().resideInAnyPackage( FEATURES.stream().map( f -> BASE + "." + f + ".." ).toArray( String[]::new ) )
                .check( production );
    }

    @Test
    void thereAreNoCyclesBetweenFeatures() {
        slices().matching( BASE + ".(*).." ).should().beFreeOfCycles().check( production );
    }

    // ---- general ---------------------------------------------------------------------------------------------

    @Test
    void dependenciesAreInjectedThroughConstructors() {
        NO_CLASSES_SHOULD_USE_FIELD_INJECTION.check( production );
    }

}
