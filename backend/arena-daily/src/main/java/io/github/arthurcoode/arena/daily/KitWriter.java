package io.github.arthurcoode.arena.daily;

import io.github.arthurcoode.arena.core.json.Json;
import io.github.arthurcoode.arena.core.kit.Language;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Grava um desafio como uma pasta de kit (seção 7), com starter e referência em cada linguagem. */
final class KitWriter {

    private static final List<Double> WEIGHTS = List.of(1.0, 1.0, 1.5);
    private static final Map<Language, List<String>> FILES = Map.of(
            Language.PYTHON, List.of("main.py", "solution.py"),
            Language.JAVASCRIPT, List.of("main.js", "solution.js"),
            Language.TYPESCRIPT, List.of("main.ts", "solution.ts"),
            Language.JAVA, List.of("Main.java", "Json.java", "BusinessError.java", "Solution.java"),
            Language.PHP, List.of("main.php", "solution.php"));

    private final Path root;

    KitWriter(Path root) {
        this.root = root;
    }

    void write(String id, LocalDate day, String tier, Model model, CaseGenerator.Suite suite) {
        Map<String, Object> kit = new LinkedHashMap<>();
        kit.put("id", id);
        kit.put("version", "1.0.0");
        kit.put("title", model.title());
        kit.put("summary", model.summary());
        kit.put("day", day.toString());
        kit.put("tier", tier);
        // Os modelos são públicos (só o sorteio é secreto): nunca vale rating (ADR 0027).
        kit.put("ranked", false);
        kit.put("languages", List.of(Language.values()).stream().map(Language::id).toList());
        Map<String, Object> limits = new LinkedHashMap<>();
        limits.put("total_timeout_ms", 40000);
        limits.put("case_timeout_ms", 2000);
        limits.put("memory_mb", 256);
        limits.put("cpus", 0.5);
        limits.put("pids", 64);
        limits.put("max_output_bytes", 65536);
        limits.put("max_submission_bytes", 262144);
        limits.put("max_files", 20);
        limits.put("allowed_extensions", List.of(".md", ".txt"));
        kit.put("limits", limits);
        List<Map<String, Object>> rounds = new ArrayList<>();
        for (int i = 0; i < model.rounds().size(); i++) {
            Map<String, Object> round = new LinkedHashMap<>();
            round.put("number", i + 1);
            round.put("title", model.rounds().get(i).title());
            round.put("duration_seconds", model.rounds().get(i).seconds());
            round.put("weight", WEIGHTS.get(i));
            rounds.add(round);
        }
        kit.put("rounds", rounds);
        text("kit.yaml", json(kit) + "\n"); // JSON é YAML válido, e sem surpresas de aspas

        Map<String, String> hints = new LinkedHashMap<>();
        for (int round = 1; round <= model.rounds().size(); round++) {
            text("spec/round-" + round + ".md", spec(model, suite, round));
            text("tests/hidden/round-" + round + ".jsonl", cases(suite.hidden(), round));
            text("tests/public/round-" + round + ".jsonl", cases(suite.shown(), round));
        }
        suite.hidden().forEach(c -> model.rules().stream().filter(r -> r.id().equals(c.rule())).findFirst()
                .ifPresent(r -> hints.put(c.name(), "Releia a regra de `" + r.op() + "` na rodada " + r.round() + ": " + r.text())));
        text("hints.yaml", json(hints) + "\n");
        for (Language language : Language.values()) {
            program(language, model);
        }
    }

    private void program(Language language, Model model) {
        String base = "/lang/" + language.id();
        for (String file : FILES.get(language)) {
            String starter = Library.resource(base + "/starter/" + file);
            text("starter/" + language.id() + "/" + file, starter);
            boolean solution = file.toLowerCase().startsWith("solution");
            text("reference/" + language.id() + "/" + file, !solution ? starter
                    : Library.resource(base + "/reference/" + file).replace("__PROGRAM__", literal(json(model.program()), language)));
        }
        text("starter/" + language.id() + "/README.md", readme(language, model));
        if (language == Language.JAVA) {
            text("reference/java/Engine.java", Library.resource("/io/github/arthurcoode/arena/daily/Engine.java")
                    .replace("package io.github.arthurcoode.arena.daily;", ""));
        }
    }

    /** O programa como texto literal da linguagem. Um literal JSON já é válido em Python, JS, TS e Java. */
    private static String literal(String json, Language language) {
        return language == Language.PHP
                ? "'" + json.replace("\\", "\\\\").replace("'", "\\'") + "'"
                : json(json);
    }

    private static String cases(List<CaseGenerator.Case> all, int round) {
        StringBuilder out = new StringBuilder();
        all.stream().filter(c -> c.round() == round).forEach(c -> {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("name", c.name());
            line.put("round", round);
            List<Object> steps = new ArrayList<>();
            c.steps().forEach(s -> {
                Map<String, Object> send = new LinkedHashMap<>();
                send.put("op", s.op());
                send.put("args", s.args());
                Map<String, Object> step = new LinkedHashMap<>();
                step.put("send", send);
                step.put("expect", s.expect());
                steps.add(step);
            });
            line.put("steps", steps);
            out.append(json(line)).append('\n');
        });
        return out.toString();
    }

    private static String spec(Model model, CaseGenerator.Suite suite, int round) {
        Model.Round info = model.rounds().get(round - 1);
        StringBuilder out = new StringBuilder("# Rodada " + round + ": " + info.title() + " (" + info.seconds() / 60 + " min)\n\n");
        if (round == 1) {
            out.append(model.summary()).append("\n\n");
        }
        for (Model.Op op : model.ops()) {
            List<Model.Rule> rules = model.rules().stream()
                    .filter(r -> r.op().equals(op.name()) && r.round() == round && !r.id().equals(op.name())).toList();
            boolean fresh = op.round() == round;
            if (op.round() > round || !fresh && rules.isEmpty()) {
                continue;
            }
            out.append("## `").append(op.name()).append("`").append(fresh ? "" : " (mudança)").append("\n\n");
            if (fresh) {
                out.append(op.text()).append("\n\n");
                op.args().stream().filter(a -> model.since(op, a) <= round).forEach(a -> out.append("- `").append(a.name()).append("`: ").append(a.text()).append('\n'));
                if (!op.args().isEmpty()) {
                    out.append('\n');
                }
            }
            if (!fresh) {
                op.args().stream().filter(a -> model.since(op, a) == round)
                        .forEach(a -> out.append("Novo argumento `").append(a.name()).append("`: ").append(a.text()).append(".\n\n"));
            }
            if (!rules.isEmpty()) {
                out.append(fresh ? "Regras, nesta ordem de checagem:\n\n" : "Acrescente:\n\n");
                rules.forEach(r -> out.append("1. ").append(r.text()).append('\n'));
                out.append('\n');
            }
        }
        suite.shown().stream().filter(c -> c.round() == round)
                .max(java.util.Comparator.comparingInt(c -> c.steps().size())).ifPresent(c -> {
            out.append("## Exemplo\n\n```\n");
            for (int i = 0; i < c.steps().size(); i++) {
                CaseGenerator.Step s = c.steps().get(i);
                Map<String, Object> send = new LinkedHashMap<>();
                send.put("id", i + 1);
                send.put("op", s.op());
                send.put("args", s.args());
                Map<String, Object> reply = new LinkedHashMap<>();
                reply.put("id", i + 1);
                reply.putAll(s.expect());
                out.append("→ ").append(json(send)).append("\n← ").append(json(reply)).append('\n');
            }
            out.append("```\n\n");
        });
        out.append("## Lembre\n\n- Uma operação que responde erro **não altera nada** e não consome id.\n")
                .append("- Erros são respondidos com `ok: false` e o código em `error`.\n");
        if (round > 1) {
            out.append("- A avaliação é cumulativa: os testes das rodadas anteriores continuam valendo.\n");
        }
        // Regras de rodadas diferentes na mesma operação: a ordem completa precisa estar escrita.
        model.ops().stream().filter(op -> op.round() < round && model.rules().stream()
                .anyMatch(r -> r.op().equals(op.name()) && r.round() == round)).forEach(op -> {
            out.append("- Ordem completa das checagens de `").append(op.name()).append("` até aqui:\n");
            model.rules().stream().filter(r -> r.op().equals(op.name()) && r.round() <= round && !r.id().equals(op.name()))
                    .forEach(r -> out.append("    1. ").append(r.text()).append('\n'));
        });
        return out.toString();
    }

    private static String readme(Language language, Model model) {
        return "# " + model.title() + " (" + language.label() + ")\n\n" + model.summary() + "\n\n"
                + "Programe em `" + FILES.get(language).getLast() + "`. O `" + language.mainFile() + "` já cuida do protocolo: um comando JSON "
                + "por linha no stdin e uma resposta JSON por linha no stdout.\n\n"
                + "```\n→ {\"id\": 1, \"op\": \"operacao\", \"args\": {}}\n← {\"id\": 1, \"ok\": true, \"data\": ...}\n"
                + "← {\"id\": 1, \"ok\": false, \"error\": \"CODIGO\"}\n```\n\n"
                + "- O **starter não resolve nada**: enviado sem mudanças, falha em todos os testes.\n"
                + "- O enunciado de cada rodada aparece quando ela começa. A avaliação é cumulativa.\n"
                + "- O stdout é só para respostas. Para depurar, escreva no stderr.\n"
                + "- Só a biblioteca padrão. Números são inteiros; argumentos podem faltar ou vir `null` quando o enunciado diz.\n"
                + "- Para rodar: `" + String.join(" ", language == Language.JAVA ? List.of("java", "Main.java") : language.command()) + "`\n\n"
                + "Compacte os arquivos num `.zip` (até 20 arquivos e 256 KB) e envie. Vale o último envio da rodada.\n";
    }

    private static String json(Object value) {
        try {
            return Json.MAPPER.writeValueAsString(value);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void text(String path, String content) {
        try {
            Path file = root.resolve(path);
            Files.createDirectories(file.getParent());
            Files.writeString(file, content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
