package com.dariomarranti.hotelassistant.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Las reglas de la arquitectura hexagonal como tests: si alguien las rompe, falla el build.
 * Las excepciones (slf4j en application, Jackson solo en application.tool) están justificadas en ADR-W5-01.
 */
@AnalyzeClasses(packages = ArchitectureTest.ROOT, importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    static final String ROOT = "com.dariomarranti.hotelassistant";

    @ArchTest
    static final ArchRule dependenciesPointInwards = layeredArchitecture()
            .consideringOnlyDependenciesInLayers()
            .layer("Domain").definedBy(ROOT + ".domain..")
            .layer("Application").definedBy(ROOT + ".application..")
            .layer("Adapters").definedBy(ROOT + ".adapter..")
            .layer("Composition root").definedBy(ROOT + ".config..")
            .whereLayer("Domain").mayOnlyBeAccessedByLayers("Application", "Adapters", "Composition root")
            .whereLayer("Application").mayOnlyBeAccessedByLayers("Adapters", "Composition root")
            .whereLayer("Adapters").mayOnlyBeAccessedByLayers("Composition root")
            .whereLayer("Composition root").mayNotBeAccessedByAnyLayer()
            .as("Las dependencias apuntan hacia adentro: adaptadores -> aplicación -> dominio");

    @ArchTest
    static final ArchRule domainIsFrameworkFree = noClasses()
            .that().resideInAPackage(ROOT + ".domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.springframework..", "com.fasterxml..", "org.slf4j..", "jakarta..")
            .as("El dominio no depende de ningún framework");

    @ArchTest
    static final ArchRule applicationDoesNotKnowSpring = noClasses()
            .that().resideInAPackage(ROOT + ".application..")
            .should().dependOnClassesThat().resideInAPackage("org.springframework..")
            .as("La aplicación no conoce a Spring: se arma en la raíz de composición (config)");

    @ArchTest
    static final ArchRule jacksonIsConfinedToTheToolPackage = noClasses()
            .that().resideInAPackage(ROOT + ".application..")
            .and().resideOutsideOfPackage(ROOT + ".application.tool..")
            .should().dependOnClassesThat().resideInAPackage("com.fasterxml..")
            .as("Jackson solo se usa en application.tool (argumentos y resultados JSON de las herramientas)");

    @ArchTest
    static final ArchRule adaptersDoNotDependOnEachOther = slices()
            .matching(ROOT + ".adapter.(*).(*)..")
            .should().notDependOnEachOther()
            .as("Los adaptadores no se conocen entre sí (se comunican por los puertos)");

    @ArchTest
    static final ArchRule applicationPackagesAreFreeOfCycles = slices()
            .matching(ROOT + ".application.(*)..")
            .should().beFreeOfCycles()
            .as("Los subpaquetes de application no forman ciclos");
}
