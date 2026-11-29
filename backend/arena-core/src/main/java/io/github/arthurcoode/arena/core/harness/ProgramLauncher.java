package io.github.arthurcoode.arena.core.harness;

import java.time.Duration;

/**
 * Sabe subir o programa do jogador. O harness não sabe (nem precisa saber) se o programa
 * roda localmente ou num container: essa é a costura que a Etapa 2 usa para plugar o
 * {@code DockerSandboxRunner} sem mudar uma linha do harness.
 */
public interface ProgramLauncher {

    PlayerProcess start(int maxOutputBytes);

    /** Folga para o processo subir, somada ao timeout do caso no aquecimento. */
    Duration bootAllowance();

    /** Descrição curta do ambiente, registrada junto do resultado. */
    String describe();
}
