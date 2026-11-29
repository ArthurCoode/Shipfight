package io.github.arthurcoode.arena.core;

import io.github.arthurcoode.arena.core.harness.LocalProcessLauncher;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.kit.KitLimits;
import io.github.arthurcoode.arena.core.kit.KitLoader;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Utilitários compartilhados pelos testes: kit real do repositório, Python, programas de teste. */
public final class TestSupport {

    private static Boolean pythonAvailable;

    private TestSupport() {
    }

    /** Raiz do repositório (onde fica a pasta kits/). */
    public static Path repoRoot() {
        String configured = System.getProperty("arena.repoRoot");
        if (configured != null && Files.isDirectory(Path.of(configured, "kits"))) {
            return Path.of(configured).toAbsolutePath().normalize();
        }
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null && !Files.isDirectory(dir.resolve("kits"))) {
            dir = dir.getParent();
        }
        if (dir == null) {
            throw new IllegalStateException("pasta kits/ não encontrada acima de " + Path.of("").toAbsolutePath());
        }
        return dir;
    }

    public static Path kitDir() {
        return repoRoot().resolve("kits").resolve("api-tarefas");
    }

    public static Kit kit() {
        return KitLoader.load(kitDir());
    }

    public static String python() {
        return LocalProcessLauncher.defaultPython();
    }

    /** Pula o teste (em vez de falhar) se não houver Python na máquina. */
    public static void assumePython() {
        if (pythonAvailable == null) {
            try {
                Process process = new ProcessBuilder(python(), "--version").redirectErrorStream(true).start();
                pythonAvailable = process.waitFor(20, TimeUnit.SECONDS) && process.exitValue() == 0;
            } catch (IOException e) {
                pythonAvailable = false;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                pythonAvailable = false;
            }
        }
        assumeTrue(pythonAvailable, "Python não encontrado (" + python() + "); defina ARENA_PYTHON");
    }

    /** Programa de teste em src/test/resources/programs/{name}. */
    public static Path program(String name) {
        try {
            return Path.of(TestSupport.class.getResource("/programs/" + name).toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    public static LocalProcessLauncher launcher(Path programDir) {
        return new LocalProcessLauncher(programDir, List.of("python", "-u", "main.py"), python());
    }

    /** Launcher com folga de boot curta: deixa os testes de TIMEOUT rápidos. */
    public static LocalProcessLauncher fastLauncher(Path programDir) {
        return new LocalProcessLauncher(programDir, List.of("python", "-u", "main.py"), python(),
                Duration.ofMillis(700));
    }

    /** Limites pequenos para testes do harness. */
    public static KitLimits limits(int caseTimeoutMs, int totalTimeoutMs) {
        return new KitLimits(totalTimeoutMs, caseTimeoutMs, 256, new BigDecimal("0.5"), 64, 65536, 262144, 20,
                List.of(".py", ".md", ".txt"));
    }
}
