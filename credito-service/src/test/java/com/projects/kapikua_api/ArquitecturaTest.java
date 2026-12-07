package com.projects.kapikua_api;

import com.projects.kapikua_api.shared.ErrorDominio;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.Entity;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.Set;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

@AnalyzeClasses(packages = "com.projects.kapikua_api", importOptions = ImportOption.DoNotIncludeTests.class)
class ArquitecturaTest {
    private static final String RAIZ = "com.projects.kapikua_api.";
    private static final Set<String> CONTEXTOS = Set.of("credito", "administracion");

    /**
     * Credito-service (fase 7) sigue la arquitectura n-tier de créditos (controller, service, repository, entity/model,
     * client, dto, error, evento, programado). Los otros contextos son otros servicios: se les habla por REST interno
     * ({@code kapikua-common}) y RabbitMQ.
     */
    private static final String CREDITO = "..kapikua_api.credito.";

    @ArchTest
    static final ArchRule eventosDeDominioNoSalenDelContexto = classes()
            .should(new ArchCondition<>("no usar eventos de dominio de otro contexto") {
                @Override
                public void check(JavaClass origen, ConditionEvents eventos) {
                    for (Dependency d : origen.getDirectDependenciesFromSelf()) {
                        var destino = d.getTargetClass();
                        if (destino.getPackageName().endsWith(".domain.event")
                                && contexto(destino).isPresent() && !contexto(destino).equals(contexto(origen))) {
                            eventos.add(SimpleConditionEvent.violated(d, d.getDescription()));
                        }
                    }
                }
            })
            .because("hacia afuera se publican eventos de integración (shared.evento) a través del traductor del contexto");

    @ArchTest
    static final ArchRule kernelCompartidoIndependiente = noClasses()
            .that().resideInAPackage("..kapikua_api.shared..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..kapikua_api.identidad..", "..kapikua_api.billetera..", "..kapikua_api.evaluacion..",
                    "..kapikua_api.credito..", "..kapikua_api.cumplimiento..", "..kapikua_api.administracion..")
            .because("el kernel compartido no conoce a ningún contexto");

    @ArchTest
    static final ArchRule nadaDeOtrosServicios = noClasses()
            .should().dependOnClassesThat().resideInAnyPackage("..kapikua_api.identidad..",
                    "..kapikua_api.billetera..", "..kapikua_api.evaluacion..", "..kapikua_api.cumplimiento..")
            .because("ningún servicio importa clases de otro: créditos les habla por REST interno (credito.client) "
                    + "y RabbitMQ, con sus propios DTO (regla 3 del plan)");

    @ArchTest
    static final ArchRule entidadesJpaEnPersistencia = classes()
            .that().areAnnotatedWith(Entity.class)
            .should().resideInAnyPackage(CREDITO + "entity..");

    @ArchTest
    static final ArchRule repositoriosEnPersistencia = classes()
            .that().areAnnotatedWith(Repository.class)
            .should().resideInAnyPackage("..kapikua_api.administracion..", CREDITO + "repository..");

    @ArchTest
    static final ArchRule controladoresEnWeb = classes()
            .that().areMetaAnnotatedWith(Controller.class)
            .should().resideInAnyPackage("..shared.infrastructure..", "..kapikua_api.administracion..",
                    CREDITO + "controller..");

    @ArchTest
    static final ArchRule capasDeCredito = layeredArchitecture().consideringOnlyDependenciesInLayers()
            .layer("Controlador").definedBy(CREDITO + "controller..")
            .layer("Programado").definedBy(CREDITO + "programado..")
            .layer("Evento").definedBy(CREDITO + "evento..")
            .layer("Servicio").definedBy(CREDITO + "service..")
            .layer("Repositorio").definedBy(CREDITO + "repository..", CREDITO + "mapper..", CREDITO + "entity..")
            .whereLayer("Controlador").mayNotBeAccessedByAnyLayer()
            .whereLayer("Programado").mayNotBeAccessedByAnyLayer()
            .whereLayer("Evento").mayNotBeAccessedByAnyLayer()
            .whereLayer("Servicio").mayOnlyBeAccessedByLayers("Controlador", "Programado", "Evento")
            // AvalesInternosController (consulta interna de identidad, RN-39) lee el repositorio directamente, como en
            // el servicio original.
            .whereLayer("Repositorio").mayOnlyBeAccessedByLayers("Servicio", "Controlador")
            .because("créditos es n-tier: la saga del desembolso y la cobranza viven en service; la tarea programada "
                    + "y los oyentes de eventos solo llaman a service");

    @ArchTest
    static final ArchRule modeloSinPersistenciaNiWeb = noClasses()
            .that().resideInAPackage(CREDITO + "model..")
            .should().dependOnClassesThat().resideInAnyPackage("jakarta.persistence..", "org.springframework..",
                    CREDITO + "entity..", CREDITO + "repository..", CREDITO + "client..")
            .because("el modelo de créditos (estados del préstamo, de la oferta y del aval) no conoce la base ni la red");

    @ArchTest
    static final ArchRule clientesInternosSoloEnLaCapaCliente = noClasses()
            .that().resideInAPackage("..kapikua_api.credito..")
            .and().resideOutsideOfPackage(CREDITO + "client..")
            .should().dependOnClassesThat().haveFullyQualifiedName("com.projects.kapikua_api.shared.cliente.ClienteInterno")
            .because("las llamadas REST internas a otros servicios pasan por credito.client");

    private static Optional<String> contexto(JavaClass clase) {
        var nombre = clase.getName();
        if (!nombre.startsWith(RAIZ)) return Optional.empty();
        var primero = nombre.substring(RAIZ.length()).split("\\.")[0];
        return CONTEXTOS.contains(primero) ? Optional.of(primero) : Optional.empty();
    }

    private interface Permitido {
        boolean test(JavaClass origen, JavaClass destino);
    }

    private static ArchCondition<JavaClass> soloDependerDe(String descripcion, Permitido permitido) {
        return new ArchCondition<>("solo depender de " + descripcion) {
            @Override
            public void check(JavaClass origen, ConditionEvents eventos) {
                var propio = contexto(origen);
                for (Dependency d : origen.getDirectDependenciesFromSelf()) {
                    var destino = d.getTargetClass();
                    var otro = contexto(destino);
                    if (otro.isPresent() && !otro.equals(propio) && !permitido.test(origen, destino)) {
                        eventos.add(SimpleConditionEvent.violated(d, d.getDescription()));
                    }
                }
            }
        };
    }
}
