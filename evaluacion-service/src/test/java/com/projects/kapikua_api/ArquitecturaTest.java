package com.projects.kapikua_api;

import com.projects.kapikua_api.evaluacion.domain.model.Evaluacion;
import com.projects.kapikua_api.shared.ErrorDominio;
import com.projects.kapikua_api.shared.domain.EventoDominio;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import jakarta.persistence.Entity;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Repository;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

@AnalyzeClasses(packages = "com.projects.kapikua_api", importOptions = ImportOption.DoNotIncludeTests.class)
class ArquitecturaTest {
    private static final String RAIZ = "com.projects.kapikua_api.";
    /**
     * Evaluación, el subdominio núcleo, es hexagonal y DDD: domain, application (puertos y casos de uso) e
     * infrastructure (adaptadores). Sus puertos de salida hacia identidad, billetera y cumplimiento son adaptadores REST.
     */
    @ArchTest
    static final ArchRule capasHexagonales = layeredArchitecture()
            .consideringOnlyDependenciesInLayers()
            .layer("Dominio").definedBy("..kapikua_api.*.domain..")
            .layer("Aplicacion").definedBy("..kapikua_api.*.application..")
            .layer("Infraestructura").definedBy("..kapikua_api.*.infrastructure..")
            .whereLayer("Infraestructura").mayNotBeAccessedByAnyLayer()
            .whereLayer("Aplicacion").mayOnlyBeAccessedByLayers("Infraestructura")
            .whereLayer("Dominio").mayOnlyBeAccessedByLayers("Aplicacion", "Infraestructura")
            .because("el dominio no conoce casos de uso ni adaptadores, y la aplicación no conoce adaptadores");

    @ArchTest
    static final ArchRule dominioSinSpring = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..")
            .because("el dominio es Java puro y se prueba sin levantar Spring");

    @ArchTest
    static final ArchRule dominioSinPersistencia = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage("jakarta.persistence..", "org.hibernate..", "java.sql..")
            .because("la persistencia vive en los adaptadores de salida");

    @ArchTest
    static final ArchRule aplicacionSinDetallesTecnicos = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.springframework.web..", "org.springframework.jdbc..", "org.springframework.data..",
                    "org.springframework.security..", "org.springframework.ui..",
                    "jakarta.persistence..", "jakarta.servlet..", "org.hibernate..")
            .because("los casos de uso solo hablan con puertos; HTTP, SQL y seguridad son adaptadores");

    @ArchTest
    static final ArchRule adaptadoresUsanPuertos = noClasses()
            .that().resideInAPackage("..infrastructure..")
            .should().dependOnClassesThat().resideInAPackage("..application.service..")
            .because("los adaptadores entran por los puertos de entrada, no por la implementación del caso de uso");

    @ArchTest
    static final ArchRule dominioAislado = noClasses()
            .that().resideInAPackage("..kapikua_api.evaluacion.domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..kapikua_api.evaluacion.application..", "..kapikua_api.evaluacion.infrastructure..",
                    "..kapikua_api.billetera..", "..kapikua_api.credito..", "..kapikua_api.identidad..",
                    "..kapikua_api.cumplimiento..")
            .because("el modelo de evaluación no conoce casos de uso, adaptadores ni otros contextos");

    @ArchTest
    static final ArchRule kernelCompartidoIndependiente = noClasses()
            .that().resideInAPackage("..kapikua_api.shared..")
            .should().dependOnClassesThat().resideInAnyPackage("..kapikua_api.evaluacion..")
            .because("el kernel compartido no conoce a ningún contexto");

    @ArchTest
    static final ArchRule nadaDeOtrosContextos = noClasses()
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..kapikua_api.billetera..", "..kapikua_api.credito..", "..kapikua_api.identidad..",
                    "..kapikua_api.cumplimiento..", "..kapikua_api.administracion..")
            .because("billetera, créditos, identidad y cumplimiento son otros servicios: se les habla por REST interno");

    @ArchTest
    static final ArchRule aplicacionSoloConSusPuertos = classes()
            .that().resideInAPackage("..kapikua_api.evaluacion.application..")
            .should().onlyDependOnClassesThat().resideInAnyPackage(
                    "..kapikua_api.evaluacion..", "..kapikua_api.shared..", "java..", "org.springframework.stereotype..",
                    "org.springframework.transaction..", "org.slf4j..", "lombok..")
            .because("los casos de uso hablan con sus puertos de salida; los clientes REST son adaptadores");

    @ArchTest
    static final ArchRule sinCiclosEntreModelos = slices()
            .matching("..kapikua_api.(*).domain..")
            .should().beFreeOfCycles();

    @ArchTest
    static final ArchRule sinCiclosEntreCasosDeUso = slices()
            .matching("..kapikua_api.(*).application..")
            .should().beFreeOfCycles();

    @ArchTest
    static final ArchRule eventosDeDominio = classes()
            .that().implement(EventoDominio.class)
            .should().resideInAPackage("..domain.event..")
            .andShould().beRecords();

    @ArchTest
    static final ArchRule paqueteDeEventos = classes()
            .that().resideInAPackage("..domain.event..")
            .should().implement(EventoDominio.class);

    @ArchTest
    static final ArchRule erroresDeDominio = classes()
            .that().resideInAPackage("..domain.error..")
            .should().beAssignableTo(ErrorDominio.class)
            .because("los errores de negocio viajan en Result, no como excepciones");

    @ArchTest
    static final ArchRule soloLasEstrategiasCreanEvaluaciones = methods()
            .that().areDeclaredIn(Evaluacion.class)
            .and().haveNameMatching("apto|aptoConAjuste|noApto")
            .should().onlyBeCalled().byClassesThat().implement(RAIZ + "evaluacion.domain.service.EstrategiaRecomendacion")
            .because("la estrategia seleccionada construye el resultado de la evaluación");

    @ArchTest
    static final ArchRule entidadesJpaEnPersistencia = classes()
            .that().areAnnotatedWith(Entity.class)
            .should().resideInAnyPackage("..infrastructure.adapter.out.persistence..");

    @ArchTest
    static final ArchRule repositoriosEnPersistencia = classes()
            .that().areAnnotatedWith(Repository.class)
            .should().resideInAnyPackage("..infrastructure.adapter.out.persistence..");

    @ArchTest
    static final ArchRule controladoresEnWeb = classes()
            .that().areMetaAnnotatedWith(Controller.class)
            .should().resideInAnyPackage("..infrastructure.adapter.in.web..", "..shared.infrastructure..");
}
