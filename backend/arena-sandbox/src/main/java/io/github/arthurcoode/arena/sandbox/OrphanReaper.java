package io.github.arthurcoode.arena.sandbox;

import java.util.List;

/**
 * Remove containers órfãos deste worker (ADR 0018).
 *
 * <p>{@code --rm} só age quando o container termina. Se o worker cair no meio de um job, o
 * container pode continuar vivo (ex.: num laço infinito). Na inicialização, o worker remove
 * tudo que tem a sua própria label {@code arena.worker}.
 */
public final class OrphanReaper {

    private OrphanReaper() {
    }

    /** @return quantos containers foram removidos */
    public static int reap(DockerClient docker, String workerId) {
        List<String> orphans = docker.containersWithLabel("arena.worker=" + workerId);
        for (String container : orphans) {
            docker.run("rm", "-f", container);
        }
        return orphans.size();
    }
}
