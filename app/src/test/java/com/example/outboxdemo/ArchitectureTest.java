package com.example.outboxdemo;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION;

/**
 * The architecture of the Gradle modules, as executable rules. It lives in {@code app} because that is where all
 * the modules meet on one classpath.
 *
 * <p>What each tool is for: <b>Gradle</b> already stops a module importing another module's code or a library it
 * did not declare (a compile error); <b>Spring Modulith</b> ({@code ModularityTests}) checks the module graph.
 * ArchUnit adds what neither can express: who may be public, which class inside a module may know how events
 * arrive, and that the published contract stays free of everything else.
 */
class ArchitectureTest {

    private static final String BASE = "com.example.outboxdemo";

    static JavaClasses production;
    /** Every direct sub-package of the base package except {@code events}: a new module is picked up with no edit here. */
    static List<String> MODULES;

    @BeforeAll
    static void importProductionClasses() {
        production = new ClassFileImporter().withImportOption( new ImportOption.DoNotIncludeTests() ).importPackages( BASE );
        MODULES = production.stream()
                .map( JavaClass::getPackageName )
                .filter( name -> name.startsWith( BASE + "." ) )
                .map( name -> name.substring( BASE.length() + 1 ).split( "\\." )[0] )
                .filter( module -> !module.equals( "events" ) )
                .distinct().sorted().toList();
    }

    private static String[] packagesOf( List<String> modules ) {
        return modules.stream().map( m -> BASE + "." + m ).toArray( String[]::new );
    }

    @Test
    void everyModuleIsDiscovered() {
        // Guards the discovery above: if it ever finds nothing, every "for each module" rule would pass vacuously.
        assertThat( MODULES ).contains( "order", "inventory", "notification" );
    }

    // ---- the shared contract ----------------------------------------------------------------------------------

    @Test
    void theEventsLibraryDependsOnNothingButJava() {
        // It is published on its own and used by producers and consumers alike: no framework, no module code.
        classes().that().resideInAPackage( BASE + ".events.." )
                .should().onlyDependOnClassesThat().resideInAnyPackage( "java..", BASE + ".events.." )
                .check( production );
    }

    // ---- module boundaries -------------------------------------------------------------------------------------

    @Test
    void modulesDoNotKnowEachOther() {
        // Also enforced by Gradle (no project dependency) and ModularityTests; stated here as a rule so it reads as one.
        for ( var module : MODULES ) {
            var others = packagesOf( MODULES.stream().filter( m -> !m.equals( module ) ).toList() );
            noClasses().that().resideInAPackage( BASE + "." + module )
                    .should().dependOnClassesThat().resideInAnyPackage( others )
                    .as( "the " + module + " module does not depend on the other modules" )
                    .check( production );
        }
    }

    @Test
    void modulesAndEventsDoNotKnowTheApplicationThatAssemblesThem() {
        noClasses().that().resideInAnyPackage( packagesOf( Stream.concat( MODULES.stream(), Stream.of( "events" ) ).toList() ) )
                .should().dependOnClassesThat().resideInAPackage( BASE ) // exactly the application's own package
                .check( production );
    }

    // ---- what a module exposes ---------------------------------------------------------------------------------

    @Test
    void repositoriesControllersAndListenersAreModuleInternals() {
        classes().that().resideInAnyPackage( packagesOf( MODULES ) ).and().areTopLevelClasses()
                .and().haveNameMatching( ".*(Repository|Controller|Listener)" )
                .should().notBePublic()
                .check( production );
    }

    @Test
    void inventoryExposesNoTypesAtAll() {
        // It is reached only through the events it listens to and publishes.
        classes().that().resideInAPackage( BASE + ".inventory" ).and().areTopLevelClasses()
                .should().notBePublic()
                .check( production );
    }

    // ---- inside the notification module -------------------------------------------------------------------------

    @Test
    void theNotificationCoreDoesNotKnowHowEventsArrive() {
        // The listener is the only class that knows the transport (in-process here, AMQP in notification-service).
        // Everything else is the module's core and must not reach for it - that is why the core moved unchanged.
        noClasses().that().resideInAPackage( BASE + ".notification" ).and().haveSimpleNameNotEndingWith( "Listener" )
                .should().dependOnClassesThat().haveSimpleNameEndingWith( "Listener" )
                .check( production );
    }

    // ---- general -----------------------------------------------------------------------------------------------

    @Test
    void dependenciesAreInjectedThroughConstructors() {
        NO_CLASSES_SHOULD_USE_FIELD_INJECTION.check( production );
    }

}
