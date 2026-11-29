package io.github.arthurcoode.arena.core.kit;

/** Públicos: o jogador vê e não pontuam. Ocultos: só existem no servidor e pontuam. */
public enum TestKind {
    PUBLIC("public"),
    HIDDEN("hidden");

    private final String directory;

    TestKind(String directory) {
        this.directory = directory;
    }

    public String directory() {
        return directory;
    }
}
