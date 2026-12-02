package io.github.arthurcoode.arena.core.harness;

import io.github.arthurcoode.arena.core.ArenaException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Roda o programa como processo local, SEM sandbox.
 *
 * <p>Regra 7 do briefing: só pode ser usado com código confiável (as soluções do próprio kit
 * ou o seu código). Código de terceiros só roda no sandbox da Etapa 2.
 */
public final class LocalProcessLauncher implements ProgramLauncher {

    public static final Duration DEFAULT_BOOT_ALLOWANCE = Duration.ofSeconds(1);

    private final Path programDir;
    private final List<String> command;
    private final Duration bootAllowance;
    private final String pythonExecutable;

    /**
     * @param entrypoint       do kit.yaml, ex.: {@code [python, -u, main.py]}
     * @param pythonExecutable substitui o "python" do entrypoint (ex.: "python3" no Linux)
     */
    public LocalProcessLauncher(Path programDir, List<String> entrypoint, String pythonExecutable,
                                Duration bootAllowance) {
        this.programDir = programDir;
        this.pythonExecutable = pythonExecutable;
        this.bootAllowance = bootAllowance;
        this.command = new ArrayList<>(entrypoint);
        if (!command.isEmpty() && command.getFirst().equals("python")) {
            command.set(0, pythonExecutable);
        }
    }

    public LocalProcessLauncher(Path programDir, List<String> entrypoint, String pythonExecutable) {
        this(programDir, entrypoint, pythonExecutable, DEFAULT_BOOT_ALLOWANCE);
    }

    /** Executável padrão: variável ARENA_PYTHON, senão "python" (Windows) ou "python3". */
    public static String defaultPython() {
        String configured = System.getenv("ARENA_PYTHON");
        if (configured != null && !configured.isBlank()) {
            return configured;
        }
        return System.getProperty("os.name", "").toLowerCase().contains("win") ? "python" : "python3";
    }

    @Override
    public PlayerProcess start(int maxOutputBytes) {
        if (!Files.isRegularFile(programDir.resolve(command.getLast()))) {
            throw new ArenaException(command.getLast() + " não encontrado em " + programDir);
        }
        ProcessBuilder builder = new ProcessBuilder(command).directory(programDir.toFile());
        builder.environment().putAll(PlayerEnvironment.PYTHON);
        try {
            return new PlayerProcess(builder.start(), maxOutputBytes, null);
        } catch (IOException e) {
            throw new ArenaException("não foi possível iniciar '" + command.getFirst() + "': " + e.getMessage()
                    + ". Configure o Python com a variável ARENA_PYTHON ou a opção --python.", e);
        }
    }

    @Override
    public Duration bootAllowance() {
        return bootAllowance;
    }

    @Override
    public String describe() {
        return "local, " + pythonExecutable + " (sem sandbox)";
    }
}
