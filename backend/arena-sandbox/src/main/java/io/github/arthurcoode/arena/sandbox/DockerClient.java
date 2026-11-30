package io.github.arthurcoode.arena.sandbox;

import io.github.arthurcoode.arena.core.ArenaException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Chamadas ao Docker CLI via {@link ProcessBuilder} (seção 11.2: "mais simples e transparente
 * que uma biblioteca no MVP"). Toda chamada tem timeout: um daemon travado não pode travar o
 * worker.
 */
public class DockerClient {

    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(30);

    private final String executable;

    public DockerClient(String executable) {
        this.executable = executable;
    }

    public DockerClient() {
        this("docker");
    }

    public String executable() {
        return executable;
    }

    public record Result(int exitCode, String stdout, String stderr) {
        public boolean ok() {
            return exitCode == 0;
        }
    }

    public Result run(Duration timeout, String... args) {
        List<String> command = new ArrayList<>();
        command.add(executable);
        command.addAll(Arrays.asList(args));
        Process process;
        try {
            process = new ProcessBuilder(command).start();
        } catch (IOException e) {
            throw new ArenaException("Docker não encontrado ('" + executable + "'): " + e.getMessage(), e);
        }
        try {
            process.getOutputStream().close(); // comandos de gerenciamento não leem stdin
        } catch (IOException ignored) {
            // já fechado
        }
        CompletableFuture<String> out = readAsync(process.getInputStream());
        CompletableFuture<String> err = readAsync(process.getErrorStream());
        try {
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                return new Result(-1, "", "timeout após " + timeout.toSeconds() + " s: " + String.join(" ", command));
            }
            return new Result(process.exitValue(), out.join(), err.join());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            return new Result(-1, "", "interrompido");
        }
    }

    public Result run(String... args) {
        return run(DEFAULT_TIMEOUT, args);
    }

    /** O daemon responde? */
    public boolean available() {
        try {
            return run(Duration.ofSeconds(20), "info", "--format", "{{.ServerVersion}}").ok();
        } catch (ArenaException e) {
            return false;
        }
    }

    /** O runtime gVisor ({@code runsc}) está registrado no daemon? */
    public boolean hasRuntime(String runtime) {
        Result result = run("info", "--format", "{{json .Runtimes}}");
        return result.ok() && result.stdout().contains("\"" + runtime + "\"");
    }

    public boolean imageExists(String image) {
        return run("image", "inspect", image).ok();
    }

    /**
     * Mata e REMOVE o container antes de voltar; melhor esforço (ele pode já ter terminado).
     *
     * <p>O {@code rm -f} vem sempre, mesmo com o {@code kill} bem-sucedido: o {@code --rm} do
     * Docker remove de forma ASSÍNCRONA, e por um instante o container morto continuaria listado
     * (o OrphanReaper e os testes veriam um "órfão" que já está indo embora).
     */
    public void killAndRemove(String containerName) {
        run(Duration.ofSeconds(15), "kill", containerName);
        run(Duration.ofSeconds(15), "rm", "-f", containerName);
    }

    public List<String> containersWithLabel(String label) {
        Result result = run("ps", "-aq", "--filter", "label=" + label);
        if (!result.ok() || result.stdout().isBlank()) {
            return List.of();
        }
        return result.stdout().lines().map(String::strip).filter(line -> !line.isEmpty()).toList();
    }

    private static CompletableFuture<String> readAsync(InputStream stream) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                return "";
            }
        });
    }
}
