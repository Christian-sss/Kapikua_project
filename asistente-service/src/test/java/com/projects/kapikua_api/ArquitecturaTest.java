package com.projects.kapikua_api;

import com.projects.kapikua_api.shared.ErrorDominio;
import com.projects.kapikua_api.shared.cliente.ClienteInterno;
import com.projects.kapikua_api.shared.identidad.ClienteIdentidad;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.stereotype.Controller;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/** Se analiza el código de este servicio; el kernel común (kapikua-common) es dependencia, no objeto de las reglas. */
@AnalyzeClasses(packages = {"com.projects.kapikua_api.asistente", "com.projects.kapikua_api.shared.infrastructure"},
        importOptions = ImportOption.DoNotIncludeTests.class)
class ArquitecturaTest {
    /** Hexagonal, como los demás servicios (ADR-08): domain, application (puertos y casos de uso) e infrastructure. */
    @ArchTest
    static final ArchRule capasHexagonales = layeredArchitecture()
            .consideringOnlyDependenciesInLayers()
            .layer("Dominio").definedBy("..kapikua_api.*.domain..")
            .layer("Aplicacion").definedBy("..kapikua_api.*.application..")
            .layer("Infraestructura").definedBy("..kapikua_api.*.infrastructure..")
            .whereLayer("Infraestructura").mayNotBeAccessedByAnyLayer()
            .whereLayer("Aplicacion").mayOnlyBeAccessedByLayers("Infraestructura")
            .whereLayer("Dominio").mayOnlyBeAccessedByLayers("Aplicacion", "Infraestructura");

    @ArchTest
    static final ArchRule dominioSinSpringNiPersistencia = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.springframework..", "jakarta.persistence..", "org.hibernate..", "java.sql..")
            .because("el dominio es Java puro y se prueba sin levantar Spring");

    @ArchTest
    static final ArchRule aplicacionSinDetallesTecnicos = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.springframework.web..", "org.springframework.jdbc..", "org.springframework.data..",
                    "org.springframework.security..", "org.springframework.ui..", "jakarta.servlet..",
                    "java.net.http..", "org.springframework.http..")
            .because("los casos de uso solo hablan con puertos; HTTP, SQL y seguridad son adaptadores");

    @ArchTest
    static final ArchRule adaptadoresUsanPuertos = noClasses()
            .that().resideInAPackage("..infrastructure..")
            .should().dependOnClassesThat().resideInAPackage("..application.service..");

    @ArchTest
    static final ArchRule nadaDeOtrosContextos = noClasses()
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..kapikua_api.billetera..", "..kapikua_api.credito..", "..kapikua_api.identidad..",
                    "..kapikua_api.cumplimiento..", "..kapikua_api.evaluacion..", "..kapikua_api.administracion..")
            .because("los demás contextos son otros servicios: se les habla por REST interno, solo de lectura");

    @ArchTest
    static final ArchRule sinCiclos = slices().matching("..kapikua_api.(*).domain..").should().beFreeOfCycles();

    @ArchTest
    static final ArchRule erroresDeDominio = classes()
            .that().resideInAPackage("..domain.error..")
            .should().beAssignableTo(ErrorDominio.class);

    @ArchTest
    static final ArchRule controladoresEnWeb = classes()
            .that().areMetaAnnotatedWith(Controller.class)
            .should().resideInAnyPackage("..infrastructure.adapter.in.web..");

    // ---- ADR-22: el asistente solo lee. Estas reglas son la barrera técnica del lado del propio servicio.

    /** El asistente no escribe en otros servicios: ni POST con el cliente interno ni el cliente de identidad completo. */
    @ArchTest
    static final ArchRule sinLlamadasQueEscriben = noClasses()
            .should().callMethod(ClienteInterno.class, "post", String.class, Object.class, Class.class, Object[].class)
            .orShould().dependOnClassesThat().areAssignableTo(ClienteIdentidad.class)
            .because("ADR-22: el asistente nunca mueve dinero ni genera códigos de un solo uso; consulta con GET y punto");

    /** Solo los adaptadores de contexto hablan con otros servicios, y solo por el cliente interno (token de solo lectura). */
    @ArchTest
    static final ArchRule soloLosAdaptadoresDeContextoLlamanAOtrosServicios = noClasses()
            .that().resideOutsideOfPackages("..adapter.out.contexto..", "..adapter.out.modelo..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.springframework.web.client..", "org.springframework.http.client..", "java.net.http..",
                    "com.projects.kapikua_api.shared.cliente..")
            .because("las llamadas a otros servicios (y al proveedor del modelo) viven en sus adaptadores de salida");
}
