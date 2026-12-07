package com.projects.kapikua_api;

import com.projects.kapikua_api.shared.ErrorDominio;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import jakarta.persistence.Entity;
import org.springframework.stereotype.Controller;
import org.springframework.data.repository.Repository;
import org.springframework.web.bind.annotation.RestController;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Identidad es n-tier (controller, service, repository, entity, client, dto, error, security). Su regla de oro en la
 * migración: solo importa de {@code kapikua-common}, nunca de otro servicio.
 */
@AnalyzeClasses(packages = "com.projects.kapikua_api", importOptions = ImportOption.DoNotIncludeTests.class)
class ArquitecturaTest {
    private static final String IDENTIDAD = "..kapikua_api.identidad.";

    @ArchTest
    static final ArchRule nadaDeOtrosServicios = noClasses()
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..kapikua_api.billetera..", "..kapikua_api.evaluacion..", "..kapikua_api.credito..",
                    "..kapikua_api.cumplimiento..", "..kapikua_api.administracion..")
            .because("un servicio solo importa de kapikua-common; con los demás habla por REST interno o RabbitMQ");

    @ArchTest
    static final ArchRule kernelCompartidoIndependiente = noClasses()
            .that().resideInAPackage("..kapikua_api.shared..")
            .should().dependOnClassesThat().resideInAPackage(IDENTIDAD)
            .because("el kernel compartido no conoce a ningún contexto");

    @ArchTest
    static final ArchRule serviciosNoConocenControladores = noClasses()
            .that().resideInAPackage(IDENTIDAD + "service..")
            .should().dependOnClassesThat().resideInAPackage(IDENTIDAD + "controller..");

    @ArchTest
    static final ArchRule entidadesNoConocenPorEncima = noClasses()
            .that().resideInAPackage(IDENTIDAD + "entity..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    IDENTIDAD + "service..", IDENTIDAD + "controller..", IDENTIDAD + "repository..",
                    IDENTIDAD + "client..", "org.springframework.web..");

    @ArchTest
    static final ArchRule repositoriosEnSuPaquete = classes()
            .that().areAssignableTo(Repository.class)
            .should().resideInAnyPackage(IDENTIDAD + "repository..");

    @ArchTest
    static final ArchRule controladoresEnSuPaquete = classes()
            .that().areMetaAnnotatedWith(Controller.class).or().areMetaAnnotatedWith(RestController.class)
            .should().resideInAnyPackage(IDENTIDAD + "controller..");

    @ArchTest
    static final ArchRule entidadesJpaEnSuPaquete = classes()
            .that().areAnnotatedWith(Entity.class)
            .should().resideInAnyPackage(IDENTIDAD + "entity..");

    @ArchTest
    static final ArchRule erroresDeNegocioSonErroresDeDominio = classes()
            .that().resideInAPackage(IDENTIDAD + "error..")
            .should().beAssignableTo(ErrorDominio.class)
            .because("los errores de negocio viajan en Result, no como excepciones");
}
