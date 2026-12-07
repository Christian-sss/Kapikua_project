package com.projects.kapikua_api;

import com.projects.kapikua_api.shared.ErrorDominio;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import jakarta.persistence.Entity;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Repository;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Cumplimiento es n-tier (controller, service, repository, model, client, dto, error). Su regla de oro en la
 * migración: solo importa de {@code kapikua-common}, nunca de otro servicio.
 */
@AnalyzeClasses(packages = "com.projects.kapikua_api", importOptions = ImportOption.DoNotIncludeTests.class)
class ArquitecturaTest {
    private static final String CUMPLIMIENTO = "..kapikua_api.cumplimiento.";

    @ArchTest
    static final ArchRule nadaDeOtrosServicios = noClasses()
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..kapikua_api.identidad..", "..kapikua_api.billetera..", "..kapikua_api.evaluacion..",
                    "..kapikua_api.credito..")
            .because("un servicio solo importa de kapikua-common; con los demás habla por REST interno o RabbitMQ");

    @ArchTest
    static final ArchRule kernelCompartidoIndependiente = noClasses()
            .that().resideInAPackage("..kapikua_api.shared..")
            .should().dependOnClassesThat().resideInAnyPackage(CUMPLIMIENTO, "..kapikua_api.administracion..")
            .because("el kernel compartido no conoce a ningún contexto");

    @ArchTest
    static final ArchRule serviciosNoConocenControladores = noClasses()
            .that().resideInAPackage(CUMPLIMIENTO + "service..")
            .should().dependOnClassesThat().resideInAPackage(CUMPLIMIENTO + "controller..");

    @ArchTest
    static final ArchRule modeloNoConocePorEncima = noClasses()
            .that().resideInAPackage(CUMPLIMIENTO + "model..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    CUMPLIMIENTO + "controller..", CUMPLIMIENTO + "repository..",
                    CUMPLIMIENTO + "client..", "org.springframework.web..")
            .because("el modelo (alertas, reclamos, parámetros) no depende de HTTP ni de la persistencia "
                    + "(sí usa el calendario hábil del servicio, como en el monolito)");

    @ArchTest
    static final ArchRule repositoriosNoConocenServicios = noClasses()
            .that().resideInAPackage(CUMPLIMIENTO + "repository..")
            .should().dependOnClassesThat().resideInAnyPackage(CUMPLIMIENTO + "service..", CUMPLIMIENTO + "controller..");

    @ArchTest
    static final ArchRule repositoriosEnSuPaquete = classes()
            .that().areAnnotatedWith(Repository.class)
            .should().resideInAnyPackage(CUMPLIMIENTO + "repository..");

    @ArchTest
    static final ArchRule controladoresEnWeb = classes()
            .that().areMetaAnnotatedWith(Controller.class)
            .should().resideInAnyPackage(CUMPLIMIENTO + "controller..", "..kapikua_api.administracion..");

    @ArchTest
    static final ArchRule entidadesJpaEnElModelo = classes()
            .that().areAnnotatedWith(Entity.class)
            .should().resideInAnyPackage(CUMPLIMIENTO + "model..");

    @ArchTest
    static final ArchRule erroresDeNegocioSonErroresDeDominio = classes()
            .that().resideInAPackage(CUMPLIMIENTO + "error..")
            .should().beAssignableTo(ErrorDominio.class)
            .because("los errores de negocio viajan en Result, no como excepciones");
}
