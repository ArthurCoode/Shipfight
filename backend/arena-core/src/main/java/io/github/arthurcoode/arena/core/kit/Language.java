package io.github.arthurcoode.arena.core.kit;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Linguagens que o jogador pode usar (ADR 0030). O comando, a imagem e as variáveis são fixos no
 * código: um kit escolhe QUAIS linguagens aceita, nunca COMO elas rodam.
 *
 * <p>Só entram linguagens que rodam a partir do código-fonte dentro do sandbox como ele é (sem rede,
 * só leitura, /tmp sem execução). Go e C# precisam compilar e ficaram de fora por isso.
 */
public enum Language {
    PYTHON("python", "Python", "main.py", "arena-sandbox-python:3.12", List.of("python", "-u", "main.py"),
            Set.of(".py"), Map.of("PYTHONUNBUFFERED", "1", "PYTHONDONTWRITEBYTECODE", "1", "PYTHONHASHSEED", "0",
            "PYTHONUTF8", "1")),
    JAVASCRIPT("javascript", "JavaScript", "main.js", "arena-sandbox-node:24", List.of("node", "main.js"),
            Set.of(".js", ".mjs", ".cjs"), Map.of()),
    TYPESCRIPT("typescript", "TypeScript", "main.ts", "arena-sandbox-node:24",
            List.of("node", "--disable-warning=ExperimentalWarning", "main.ts"), Set.of(".ts", ".mts"), Map.of()),
    // Heap e JIT contidos: cabem nos 256 MB e 0,5 CPU do sandbox. Roda do fonte, sem gravar .class.
    JAVA("java", "Java", "Main.java", "arena-sandbox-java:25", List.of("java", "-Xshare:auto", "-XX:TieredStopAtLevel=1",
            "-XX:+UseSerialGC", "-XX:-UsePerfData", "-Xmx128m", "-Dstdout.encoding=UTF-8", "-Dstdin.encoding=UTF-8", "Main.java"),
            Set.of(".java"), Map.of()),
    PHP("php", "PHP", "main.php", "arena-sandbox-php:8.4", List.of("php", "main.php"), Set.of(".php"), Map.of());

    private final String id;
    private final String label;
    private final String mainFile;
    private final String image;
    private final List<String> command;
    private final Set<String> extensions;
    private final Map<String, String> environment;

    Language(String id, String label, String mainFile, String image, List<String> command, Set<String> extensions,
             Map<String, String> environment) {
        this.id = id;
        this.label = label;
        this.mainFile = mainFile;
        this.image = image;
        this.command = command;
        this.extensions = extensions;
        this.environment = environment;
    }

    public static Language of(String id) {
        return Arrays.stream(values()).filter(l -> l.id.equals(id)).findFirst()
                .orElseThrow(() -> new KitException("linguagem não suportada: " + id));
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    /**
     * Folga para o programa subir, somada ao prazo do primeiro caso. O Java compila o fonte a cada
     * subida: com a máquina ocupada, passa fácil de 3 s. O prazo dos casos é igual para todos.
     */
    public Duration bootAllowance() {
        return Duration.ofSeconds(this == JAVA ? 15 : 3);
    }

    /** O arquivo que o sandbox executa: precisa estar na raiz do zip. */
    public String mainFile() {
        return mainFile;
    }

    public String image() {
        return image;
    }

    public List<String> command() {
        return command;
    }

    public Set<String> extensions() {
        return extensions;
    }

    public Map<String, String> environment() {
        return environment;
    }
}
