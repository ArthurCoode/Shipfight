package io.github.arthurcoode.arena.sandbox;

import io.github.arthurcoode.arena.core.ArenaException;

import java.util.Map;

/**
 * Runtime do container: gVisor ou, só em desenvolvimento, o runc padrão (seção 11.3).
 *
 * <p>Regra: sem gVisor, o runner RECUSA iniciar, a menos que
 * {@code ARENA_ALLOW_INSECURE_RUNTIME=true}. Nunca usar essa flag em produção.
 */
public enum SandboxRuntime {
    /** gVisor: um kernel em espaço de usuário entre o jogador e o kernel real do host. */
    GVISOR("runsc"),
    /** runc padrão do Docker: isola com namespaces/cgroups, mas compartilha o kernel do host. */
    INSECURE_RUNC(null);

    public static final String INSECURE_FLAG = "ARENA_ALLOW_INSECURE_RUNTIME";

    private final String dockerRuntime;

    SandboxRuntime(String dockerRuntime) {
        this.dockerRuntime = dockerRuntime;
    }

    /** Valor de {@code --runtime}, ou {@code null} para o padrão do daemon. */
    public String dockerRuntime() {
        return dockerRuntime;
    }

    public boolean insecure() {
        return this == INSECURE_RUNC;
    }

    /** Decide o runtime ou recusa. Separado do Docker para ser testável sem daemon. */
    public static SandboxRuntime resolve(boolean gvisorAvailable, Map<String, String> environment) {
        if (gvisorAvailable) {
            return GVISOR;
        }
        if ("true".equalsIgnoreCase(environment.getOrDefault(INSECURE_FLAG, "").strip())) {
            return INSECURE_RUNC;
        }
        throw new ArenaException("gVisor (runsc) não está instalado no Docker. O runner se recusa a rodar "
                + "código de jogador sem ele. Em DESENVOLVIMENTO, defina " + INSECURE_FLAG
                + "=true para usar o runtime padrão (nunca em produção).");
    }

    public static SandboxRuntime detect(DockerClient docker, Map<String, String> environment) {
        return resolve(docker.hasRuntime(GVISOR.dockerRuntime), environment);
    }
}
