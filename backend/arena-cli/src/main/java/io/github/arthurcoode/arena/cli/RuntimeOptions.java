package io.github.arthurcoode.arena.cli;

import io.github.arthurcoode.arena.core.ArenaException;
import io.github.arthurcoode.arena.core.harness.LocalProcessLauncher;
import io.github.arthurcoode.arena.core.kit.Kit;
import picocli.CommandLine.Option;

import java.nio.file.Files;
import java.nio.file.Path;

/** Opções de execução compartilhadas por evaluate e score. */
final class RuntimeOptions {

    @Option(names = "--python", description = "Executável do Python (padrão: ARENA_PYTHON, python ou python3).")
    String python = LocalProcessLauncher.defaultPython();

    @Option(names = "--trusted", description = "Confirma que o código é seu ou do kit: na Etapa 1 ele roda SEM sandbox.")
    boolean trusted;

    /**
     * Regra 7 do briefing: nenhum código de jogador roda fora do sandbox. Até a Etapa 2, o
     * único jeito de rodar é localmente, então o usuário precisa assumir isso explicitamente.
     */
    void requireTrusted() {
        if (!trusted) {
            throw new ArenaException("na Etapa 1 a avaliação roda o Python LOCALMENTE, sem sandbox. "
                    + "Use só com código seu ou do kit e confirme com --trusted. "
                    + "Para código de terceiros, use tools/arena_local.py --docker até a Etapa 2.");
        }
    }

    LocalProcessLauncher launcher(Kit kit, Path programDir) {
        if (!Files.isDirectory(programDir)) {
            throw new ArenaException("a submissão precisa ser uma pasta com main.py: " + programDir);
        }
        return new LocalProcessLauncher(programDir, kit.entrypoint(), python);
    }
}
