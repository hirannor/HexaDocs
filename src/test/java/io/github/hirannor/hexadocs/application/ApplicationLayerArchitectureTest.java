package io.github.hirannor.hexadocs.application;

import io.github.hirannor.hexadocs.HexaDocsApplication;
import org.junit.jupiter.api.Test;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Enforces that application services never depend on use cases or other application services. A use case is an
 * entry point for inbound adapters and pipeline event handlers, not an internal contract: a service works through
 * domain repositories, aggregate behaviour, outbound ports and focused internal components instead.
 * <p>
 * Checked with plain reflection over the compiled main classes, so it needs no architecture-testing library. Every
 * class in a {@code service} package of the application layer (services, processing strategies, schedulers) is
 * checked: none of its constructor parameters or instance fields may be a use-case interface (a type in a
 * {@code usecase} package) or an {@link Service @Service} class.
 */
class ApplicationLayerArchitectureTest {

    private static final String APPLICATION_PACKAGE = "io.github.hirannor.hexadocs.application";

    /**
     * Classes allowed to call a use case, with the reason. An entry point that only triggers a use case, like an
     * inbound adapter, belongs here; a service never does.
     */
    private static final Map<String, String> ENTRY_POINTS = Map.of(
            "io.github.hirannor.hexadocs.application.ingestionpipeline.service.StalledIngestionJobRecoveryScheduler",
            "a timer trigger that only starts the StalledIngestionJobRecovering use case, like an inbound adapter");

    @Test
    void applicationServicesDependOnNoUseCaseOrOtherService() throws Exception {
        final List<Class<?>> checked = serviceClasses().stream()
                .filter(type -> !ENTRY_POINTS.containsKey(type.getName()))
                .toList();

        final List<String> violations = new ArrayList<>();
        checked.forEach(type -> collaborators(type).stream()
                .filter(ApplicationLayerArchitectureTest::isUseCaseOrService)
                .map(dependency -> type.getName() + " -> " + dependency.getName())
                .forEach(violations::add));

        assertThat(checked).as("application service classes found").isNotEmpty();
        assertThat(violations).as("application services that depend on a use case or another service").isEmpty();
    }

    @Test
    void entryPointExceptionsStillExist() throws Exception {
        final List<String> names = serviceClasses().stream().map(Class::getName).toList();

        assertThat(names).containsAll(ENTRY_POINTS.keySet());
    }

    private static boolean isUseCaseOrService(final Class<?> dependency) {
        final boolean useCase = dependency.isInterface()
                && dependency.getPackageName().startsWith(APPLICATION_PACKAGE)
                && Arrays.asList(dependency.getPackageName().split("\\.")).contains("usecase");

        return useCase || dependency.isAnnotationPresent(Service.class);
    }

    private static List<Class<?>> collaborators(final Class<?> type) {
        final List<Class<?>> collaborators = new ArrayList<>();

        for (final Constructor<?> constructor : type.getDeclaredConstructors()) {
            collaborators.addAll(Arrays.asList(constructor.getParameterTypes()));
        }

        for (final Field field : type.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())) {
                collaborators.add(field.getType());
            }
        }

        return collaborators;
    }

    private static List<Class<?>> serviceClasses() throws IOException, URISyntaxException {
        final Path classesRoot = Path.of(HexaDocsApplication.class.getProtectionDomain().getCodeSource().getLocation()
                .toURI());
        final Path applicationRoot = classesRoot.resolve(APPLICATION_PACKAGE.replace('.', '/'));

        try (Stream<Path> files = Files.walk(applicationRoot)) {
            return files.filter(file -> file.toString().endsWith(".class"))
                    .map(file -> classesRoot.relativize(file).toString())
                    .map(name -> name.substring(0, name.length() - ".class".length()).replace('\\', '.')
                            .replace('/', '.'))
                    .filter(name -> !name.contains("$"))
                    .filter(name -> Arrays.asList(name.split("\\.")).contains("service"))
                    .<Class<?>>map(ApplicationLayerArchitectureTest::load)
                    .toList();
        }
    }

    private static Class<?> load(final String name) {
        try {
            return Class.forName(name, false, ApplicationLayerArchitectureTest.class.getClassLoader());
        } catch (final ClassNotFoundException e) {
            throw new IllegalStateException("Compiled class not loadable: " + name, e);
        }
    }
}
