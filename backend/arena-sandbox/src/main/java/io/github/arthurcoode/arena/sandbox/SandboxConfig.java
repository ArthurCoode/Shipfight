package io.github.arthurcoode.arena.sandbox;

import java.nio.file.Path;
import java.util.Map;

/**
 * Configuração do runner.
 *
 * @param workspaceBase pasta-base dos jobs (padrão: {@code <tmp>/arena}; variável ARENA_WORKSPACE_DIR)
 * @param workerId      identifica os containers deste worker (variável ARENA_WORKER_ID; padrão "cli")
 * @param environment   ambiente lido para a trava ARENA_ALLOW_INSECURE_RUNTIME
 */
public record SandboxConfig(DockerClient docker, Path workspaceBase, String workerId,
                            Map<String, String> environment) {

    public static SandboxConfig fromEnvironment() {
        Map<String, String> env = System.getenv();
        Path base = env.containsKey("ARENA_WORKSPACE_DIR")
                ? Path.of(env.get("ARENA_WORKSPACE_DIR"))
                : Path.of(System.getProperty("java.io.tmpdir"), "arena");
        return new SandboxConfig(new DockerClient(env.getOrDefault("ARENA_DOCKER", "docker")), base,
                env.getOrDefault("ARENA_WORKER_ID", "cli"), env);
    }
}
