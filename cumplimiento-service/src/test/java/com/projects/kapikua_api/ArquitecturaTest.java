package com.projects.kapikua_api;

import com.projects.kapikua_api.shared.ErrorDominio;
import com.projects.kapikua_api.shared.mensajeria.ConsumoIdempotente;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import jakarta.persistence.Entity;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Repository;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/**
 * Cumplimiento sigue la arquitectura hexagonal (domain, application con sus puertos, infrastructure con sus
 * adaptadores), con las mismas reglas que billetera-service. Es un solo contexto, así que no hay reglas entre contextos.
 */
@AnalyzeClasses(packages = "com.projects.kapikua_api", importOptions = ImportOption.DoNotIncludeTests.class)
class ArquitecturaTest {
    private static final String CUMPLIMIENTO = "..kapikua_api.cumplimiento.";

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
    static final ArchRule adaptadoresDeEntradaSoloConPuertosDeEntrada = noClasses()
            .that().resideInAPackage("..infrastructure.adapter.in..")
            .should().dependOnClassesThat().resideInAnyPackage("..application.port.out..", "..domain.service..")
            .because("los controladores y oyentes solo llaman a los casos de uso (port.in)");

    @ArchTest
    static final ArchRule idempotenciaSoloEnElOyenteDeEventos = noClasses()
            .that().resideInAPackage(CUMPLIMIENTO + ".")
            .and().resideOutsideOfPackage("..infrastructure.adapter.in.evento..")
            .should().dependOnClassesThat().areAssignableTo(ConsumoIdempotente.class)
            .because("la idempotencia del consumo es del adaptador que recibe el evento, no del caso de uso");

    @ArchTest
    static final ArchRule kernelCompartidoIndependiente = noClasses()
            .that().resideInAPackage("..kapikua_api.shared..")
            .should().dependOnClassesThat().resideInAnyPackage(CUMPLIMIENTO + ".", "..kapikua_api.administracion..")
            .because("el kernel compartido no conoce a ningún contexto");

    @ArchTest
    static final ArchRule nadaDeOtrosContextos = noClasses()
            .should().dependOnClassesThat().resideInAnyPackage("..kapikua_api.identidad..", "..kapikua_api.billetera..",
                    "..kapikua_api.evaluacion..", "..kapikua_api.credito..")
            .because("cumplimiento habla con los otros servicios por REST interno (kapikua-common) y RabbitMQ");

    @ArchTest
    static final ArchRule sinCiclosEntreModelos = slices()
            .matching("..kapikua_api.(*).domain..")
            .should().beFreeOfCycles();

    @ArchTest
    static final ArchRule sinCiclosEntreCasosDeUso = slices()
            .matching("..kapikua_api.(*).application..")
            .should().beFreeOfCycles();

    @ArchTest
    static final ArchRule erroresDeDominio = classes()
            .that().resideInAPackage("..domain.error..")
            .should().beAssignableTo(ErrorDominio.class)
            .because("los errores de negocio viajan en Result, no como excepciones");

    @ArchTest
    static final ArchRule entidadesJpaEnPersistencia = classes()
            .that().areAnnotatedWith(Entity.class)
            .should().resideInAPackage("..infrastructure.adapter.out.persistence..");

    @ArchTest
    static final ArchRule repositoriosEnPersistencia = classes()
            .that().areAnnotatedWith(Repository.class)
            .should().resideInAPackage("..infrastructure.adapter.out.persistence..");

    @ArchTest
    static final ArchRule controladoresEnWeb = classes()
            .that().areMetaAnnotatedWith(Controller.class)
            .should().resideInAPackage("..infrastructure.adapter.in.web..");

    @ArchTest
    static final ArchRule cumplimientoSoloPorSusPuertosDeEntrada = noClasses()
            .that().resideOutsideOfPackage(CUMPLIMIENTO + ".")
            .should().dependOnClassesThat().resideInAnyPackage(
                    CUMPLIMIENTO + "application.service..", CUMPLIMIENTO + "application.port.out..",
                    CUMPLIMIENTO + "domain.model..", CUMPLIMIENTO + "domain.service..", CUMPLIMIENTO + "infrastructure..")
            .because("fuera de cumplimiento solo se conocen sus puertos de entrada");

    @ArchTest
    static final ArchRule clientesInternosSoloEnAdaptadores = noClasses()
            .that().resideInAPackage(CUMPLIMIENTO + ".")
            .and().resideOutsideOfPackage(CUMPLIMIENTO + "infrastructure.adapter.out.contexto..")
            .should().dependOnClassesThat().resideInAnyPackage("..kapikua_api.shared.identidad..",
                    "..kapikua_api.shared.cliente..")
            .orShould().dependOnClassesThat().haveSimpleName("ParametrosCliente")
            .because("Cumplimiento ve Billetera, Crédito e Identidad solo desde sus adaptadores de salida");
}
