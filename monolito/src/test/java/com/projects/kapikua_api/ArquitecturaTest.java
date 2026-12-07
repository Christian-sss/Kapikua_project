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
    private static final Set<String> CONTEXTOS = Set.of("identidad", "credito", "cumplimiento", "administracion");

    /**
     * Créditos sigue una arquitectura n-tier (controller, service, repository, entity/model, client, dto, error...).
     * Las reglas hexagonales (domain/application/infrastructure) se fueron con Billetera y Evaluación a sus servicios.
     */
    private static final String IDENTIDAD = "..kapikua_api.identidad.";
    private static final String CUMPLIMIENTO = "..kapikua_api.cumplimiento.";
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
    static final ArchRule nadaDeEvaluacionService = noClasses()
            .should().dependOnClassesThat().resideInAnyPackage("..kapikua_api.evaluacion..")
            .because("evaluación salió a su servicio: créditos le habla por REST interno (EvaluacionCliente) y con sus propios DTO");

    @ArchTest
    static final ArchRule nadaDeBilleteraService = noClasses()
            .should().dependOnClassesThat().resideInAnyPackage("..kapikua_api.billetera..")
            .because("billetera salió a su servicio: créditos le habla por REST interno (BilleteraCliente) y RabbitMQ");

    @ArchTest
    static final ArchRule nadaDeCumplimientoService = noClasses()
            .should().dependOnClassesThat().resideInAnyPackage("..kapikua_api.cumplimiento..")
            .because("cumplimiento salió a su servicio: el monolito le habla por REST interno y RabbitMQ");

    @ArchTest
    static final ArchRule entidadesJpaEnPersistencia = classes()
            .that().areAnnotatedWith(Entity.class)
            .should().resideInAnyPackage(IDENTIDAD + "entity..", CUMPLIMIENTO + "model..", CREDITO + "entity..");

    @ArchTest
    static final ArchRule repositoriosEnPersistencia = classes()
            .that().areAnnotatedWith(Repository.class)
            .should().resideInAnyPackage("..kapikua_api.administracion..", CUMPLIMIENTO + "repository..",
                    CREDITO + "repository..");

    @ArchTest
    static final ArchRule controladoresEnWeb = classes()
            .that().areMetaAnnotatedWith(Controller.class)
            .should().resideInAnyPackage("..shared.infrastructure..",
                    "..kapikua_api.administracion..", IDENTIDAD + "controller..", CUMPLIMIENTO + "controller..",
                    CREDITO + "controller..");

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
