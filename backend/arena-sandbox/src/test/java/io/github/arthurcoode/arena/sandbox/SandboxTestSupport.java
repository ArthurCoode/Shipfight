package io.github.arthurcoode.arena.sandbox;

import io.github.arthurcoode.arena.core.ArenaException;
import io.github.arthurcoode.arena.core.kit.KitLimits;

import java.math.BigDecimal;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Pré-condições dos testes que usam Docker de verdade.
 *
 * <p>Sem Docker, ou sem gVisor e sem ARENA_ALLOW_INSECURE_RUNTIME, os testes são PULADOS. No CI,
 * {@code ARENA_REQUIRE_SANDBOX=true} transforma o "pular" em FALHA: lá o critério de aceite é
 * justamente rodar tudo com gVisor.
 */
final class SandboxTestSupport {

    static final String IMAGE = "arena-sandbox-python:3.12";
    static final DockerClient DOCKER = new DockerClient();
    private static SandboxRuntime runtime;
    private static String unavailableReason;

    private SandboxTestSupport() {
    }

    static synchronized SandboxRuntime requireSandbox() {
        if (runtime == null && unavailableReason == null) {
            unavailableReason = prepare();
        }
        if (unavailableReason != null) {
            if ("true".equalsIgnoreCase(System.getenv("ARENA_REQUIRE_SANDBOX"))) {
                fail("ARENA_REQUIRE_SANDBOX=true, mas: " + unavailableReason);
            }
            assumeTrue(false, unavailableReason);
        }
        if ("true".equalsIgnoreCase(System.getenv("ARENA_REQUIRE_GVISOR")) && runtime != SandboxRuntime.GVISOR) {
            fail("ARENA_REQUIRE_GVISOR=true, mas o runtime é " + runtime);
        }
        return runtime;
    }

    private static String prepare() {
        if (!DOCKER.available()) {
            return "Docker indisponível";
        }
        try {
            runtime = SandboxRuntime.detect(DOCKER, System.getenv());
        } catch (ArenaException e) {
            return e.getMessage();
        }
        if (!DOCKER.imageExists(IMAGE)) {
            Path context = repoRoot().resolve("sandbox/python");
            DockerClient.Result build = DOCKER.run(Duration.ofMinutes(10), "build", "-t", IMAGE, context.toString());
            if (!build.ok()) {
                return "não foi possível construir a imagem " + IMAGE + ": " + build.stderr();
            }
        }
        return null;
    }

    static Path repoRoot() {
        String configured = System.getProperty("arena.repoRoot");
        Path dir = configured != null ? Path.of(configured) : Path.of("").toAbsolutePath();
        while (dir != null && !Files.isDirectory(dir.resolve("kits"))) {
            dir = dir.getParent();
        }
        if (dir == null) {
            throw new IllegalStateException("pasta kits/ não encontrada");
        }
        return dir.toAbsolutePath().normalize();
    }

    static Path attack(String name) {
        try {
            return Path.of(SandboxTestSupport.class.getResource("/attacks/" + name).toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Os limites do kit api-tarefas (seção 7.1). */
    static KitLimits kitLimits() {
        return new KitLimits(20000, 2000, 256, new BigDecimal("0.5"), 64, 65536, 262144, 20,
                List.of(".py", ".md", ".txt"));
    }

    static DockerSandboxLauncher launcher(Path programDir, String jobId) {
        return new DockerSandboxLauncher(DOCKER, requireSandbox(), IMAGE, List.of("python", "-u", "main.py"),
                kitLimits(), programDir, jobId, "test", message -> { });
    }
}
