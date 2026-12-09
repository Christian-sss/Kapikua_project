package com.projects.kapikua_api;

import com.projects.kapikua_api.shared.ErrorDominio;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import jakarta.persistence.Entity;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Repository;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/**
 * Identidad sigue la arquitectura hexagonal (domain, application con sus puertos, infrastructure con sus adaptadores),
 * con las mismas reglas que billetera-service. Además, la seguridad queda en los bordes: solo los adaptadores de salida
 * y la configuración de Spring tocan BCrypt y el JWT; el dominio y los casos de uso no conocen Spring Security, jjwt ni
 * JPA. Es un solo contexto, así que no hay reglas entre contextos.
 */
@AnalyzeClasses(packages = "com.projects.kapikua_api", importOptions = ImportOption.DoNotIncludeTests.class)
class ArquitecturaTest {
    private static final String IDENTIDAD = "..kapikua_api.identidad.";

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

    /** Lo único de Spring que admite la aplicación, igual que en billetera: sus anotaciones de componente y transacción. */
    @ArchTest
    static final ArchRule aplicacionSoloConAnotacionesDeSpring = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat(resideInAPackage("org.springframework..")
                    .and(DescribedPredicate.not(resideInAnyPackage("org.springframework.stereotype..",
                            "org.springframework.transaction.annotation..", "org.springframework.beans.factory.annotation.."))))
            .because("de Spring, los casos de uso solo usan @Service, @Transactional y @Value");

    @ArchTest
    static final ArchRule dominioYAplicacionSinJwtNiSeguridad = noClasses()
            .that().resideInAnyPackage("..domain..", "..application..")
            .should().dependOnClassesThat().resideInAnyPackage("io.jsonwebtoken..", "org.springframework.security..",
                    "javax.crypto..")
            .because("el JWT y el cifrado de contraseñas están detrás de EmisorTokenPort y CifradorContrasenaPort");

    @ArchTest
    static final ArchRule bcryptYJwtSoloEnAdaptadoresYConfiguracion = noClasses()
            .that().resideInAPackage(IDENTIDAD + ".")
            .and().resideOutsideOfPackages(IDENTIDAD + "infrastructure.adapter.out.externo..", IDENTIDAD + "infrastructure.config..")
            .should().dependOnClassesThat().resideInAnyPackage("io.jsonwebtoken..", "org.springframework.security.crypto..",
                    "javax.crypto..")
            .because("solo el adaptador de BCrypt, el del JWT y SecurityConfig tocan el cifrado y los tokens");

    @ArchTest
    static final ArchRule adaptadoresUsanPuertos = noClasses()
            .that().resideInAPackage("..infrastructure..")
            .should().dependOnClassesThat().resideInAPackage("..application.service..")
            .because("los adaptadores entran por los puertos de entrada, no por la implementación del caso de uso");

    @ArchTest
    static final ArchRule adaptadoresDeEntradaSoloConPuertosDeEntrada = noClasses()
            .that().resideInAnyPackage("..infrastructure.adapter.in..", "..infrastructure.config..")
            .should().dependOnClassesThat().resideInAnyPackage("..application.port.out..", "..domain.service..",
                    "..infrastructure.adapter.out..")
            .because("los controladores y el filtro de sesión solo llaman a los casos de uso (port.in)");

    @ArchTest
    static final ArchRule kernelCompartidoIndependiente = noClasses()
            .that().resideInAPackage("..kapikua_api.shared..")
            .should().dependOnClassesThat().resideInAnyPackage(IDENTIDAD + ".", "..kapikua_api.administracion..")
            .because("el kernel compartido no conoce a ningún contexto");

    @ArchTest
    static final ArchRule nadaDeOtrosContextos = noClasses()
            .should().dependOnClassesThat().resideInAnyPackage("..kapikua_api.billetera..", "..kapikua_api.evaluacion..",
                    "..kapikua_api.credito..", "..kapikua_api.cumplimiento..", "..kapikua_api.administracion..")
            .because("un servicio solo importa de kapikua-common; con los demás habla por REST interno o RabbitMQ");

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
            .that().areAssignableTo(org.springframework.data.repository.Repository.class)
            .or().areAnnotatedWith(Repository.class)
            .should().resideInAPackage("..infrastructure.adapter.out.persistence..");

    @ArchTest
    static final ArchRule controladoresEnWeb = classes()
            .that().areMetaAnnotatedWith(Controller.class)
            .should().resideInAPackage("..infrastructure.adapter.in.web..");

    @ArchTest
    static final ArchRule identidadSoloPorSusPuertosDeEntrada = noClasses()
            .that().resideOutsideOfPackage(IDENTIDAD + ".")
            .should().dependOnClassesThat().resideInAnyPackage(
                    IDENTIDAD + "application.service..", IDENTIDAD + "application.port.out..",
                    IDENTIDAD + "domain.model..", IDENTIDAD + "domain.service..", IDENTIDAD + "infrastructure..")
            .because("fuera de identidad solo se conocen sus puertos de entrada");

    @ArchTest
    static final ArchRule clientesInternosSoloEnAdaptadores = noClasses()
            .that().resideInAPackage(IDENTIDAD + ".")
            .and().resideOutsideOfPackage(IDENTIDAD + "infrastructure.adapter.out.contexto..")
            .should().dependOnClassesThat().resideInAnyPackage("..kapikua_api.shared.cliente..")
            .because("Identidad ve Billetera y Crédito solo desde sus adaptadores de salida");

    /** Si una regla no encuentra clases, no protege nada: las capas deben existir y tener contenido. */
    @ArchTest
    static final ArchRule existenLasTresCapas = classes()
            .that().resideInAPackage("com.projects.kapikua_api.identidad..")
            .should().resideInAnyPackage(IDENTIDAD + "domain..", IDENTIDAD + "application..", IDENTIDAD + "infrastructure..")
            .because("todo identidad está en domain, application o infrastructure");
}
