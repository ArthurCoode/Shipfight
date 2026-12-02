package io.github.arthurcoode.arena.core.harness;

import java.util.Map;

/** Variáveis de ambiente fixas do programa do jogador (ADR 0016). */
public final class PlayerEnvironment {

    /**
     * <ul>
     *   <li>PYTHONUNBUFFERED: sem isso, {@code print} sem flush não chega ao harness (TIMEOUT falso).</li>
     *   <li>PYTHONDONTWRITEBYTECODE: {@code /app} é só leitura; não tente gravar __pycache__.</li>
     *   <li>PYTHONHASHSEED=0: ordem de iteração de set/dict de strings igual em toda execução.</li>
     *   <li>PYTHONUTF8: stdin/stdout em UTF-8 também no Windows (lá o padrão do pipe é cp1252).</li>
     * </ul>
     */
    public static final Map<String, String> PYTHON = Map.of(
            "PYTHONUNBUFFERED", "1",
            "PYTHONDONTWRITEBYTECODE", "1",
            "PYTHONHASHSEED", "0",
            "PYTHONUTF8", "1");

    /** Variáveis do programa pelo comando que o sobe: só o Python precisa delas. */
    public static Map<String, String> of(java.util.List<String> command) {
        return !command.isEmpty() && command.getFirst().startsWith("python") ? PYTHON : Map.of();
    }

    private PlayerEnvironment() {
    }
}
