package io.github.arthurcoode.arena.core.kit;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Lê e valida o {@code kit.yaml}.
 *
 * <p>O mapeamento é manual (YAML → árvore → records) em vez de anotações do Jackson. Assim
 * cada campo inválido gera uma mensagem clara em português, e o modelo fica livre de
 * anotações de biblioteca.
 */
public final class KitLoader {

    /** USE_BIG_DECIMAL_FOR_FLOATS: pesos e CPUs viram BigDecimal exatos, nunca double. */
    private static final YAMLMapper YAML = YAMLMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

    private static final List<String> REQUIRED = List.of(
            "id", "version", "title", "limits", "rounds");

    /** Exigidos quando o kit não declara "languages". */
    private static final List<String> SINGLE_LANGUAGE = List.of("language", "runtime_image", "entrypoint");

    private KitLoader() {
    }

    public static Kit load(Path root) {
        Path file = root.resolve("kit.yaml");
        if (!Files.isRegularFile(file)) {
            throw new KitException("kit.yaml não encontrado em " + root);
        }
        JsonNode config;
        try {
            config = YAML.readTree(file.toFile());
        } catch (IOException e) {
            throw new KitException("kit.yaml inválido: " + e.getMessage(), e);
        }
        if (config == null || !config.isObject()) {
            throw new KitException("kit.yaml inválido: o conteúdo precisa ser um mapa");
        }
        boolean multi = config.hasNonNull("languages");
        List<String> missing = (multi ? REQUIRED.stream() : Stream.concat(REQUIRED.stream(), SINGLE_LANGUAGE.stream()))
                .filter(key -> !config.hasNonNull(key)).toList();
        if (!missing.isEmpty()) {
            throw new KitException("kit.yaml sem os campos: " + String.join(", ", missing));
        }

        List<Language> languages = multi ? languages(config.get("languages"))
                : List.of(Language.of(text(config, "language", "kit.yaml")));
        Language first = languages.getFirst();

        return new Kit(
                root,
                text(config, "id", "kit.yaml"),
                text(config, "version", "kit.yaml"),
                text(config, "title", "kit.yaml"),
                first.id(),
                multi ? first.image() : text(config, "runtime_image", "kit.yaml"),
                multi ? first.command() : entrypoint(config.get("entrypoint")),
                limits(config.get("limits")),
                rounds(config.get("rounds")),
                hints(root.resolve("hints.yaml")),
                ranked(config.get("ranked")),
                tier(config.get("tier")),
                day(config.get("day")),
                config.hasNonNull("summary") ? config.get("summary").asText() : "",
                languages,
                multi);
    }

    private static List<Language> languages(JsonNode node) {
        if (!node.isArray() || node.isEmpty()) {
            throw new KitException("kit.yaml: 'languages' precisa ser uma lista não vazia");
        }
        List<Language> out = new ArrayList<>();
        node.forEach(item -> out.add(Language.of(item.asText())));
        return out.stream().distinct().toList();
    }

    private static String tier(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!List.of("JUNIOR", "PLENO", "SENIOR").contains(node.asText())) {
            throw new KitException("kit.yaml: 'tier' precisa ser JUNIOR, PLENO ou SENIOR");
        }
        return node.asText();
    }

    private static LocalDate day(JsonNode node) {
        try {
            return node == null || node.isNull() ? null : LocalDate.parse(node.asText());
        } catch (DateTimeParseException e) {
            throw new KitException("kit.yaml: 'day' precisa ser uma data AAAA-MM-DD");
        }
    }

    /** Ausente = treino: esquecer o campo nunca torna competitivo um kit público (ADR 0027). */
    private static boolean ranked(JsonNode node) {
        if (node == null) {
            return false;
        }
        if (!node.isBoolean()) {
            throw new KitException("kit.yaml: 'ranked' precisa ser true ou false");
        }
        return node.booleanValue();
    }

    /** {@code hints.yaml}: mapa "nome do caso" → "dica". Opcional. */
    private static Map<String, String> hints(Path file) {
        if (!Files.isRegularFile(file)) {
            return Map.of();
        }
        JsonNode node;
        try {
            node = YAML.readTree(file.toFile());
        } catch (IOException e) {
            throw new KitException("hints.yaml inválido: " + e.getMessage(), e);
        }
        if (node == null || node.isMissingNode() || node.isNull()) {
            return Map.of();
        }
        if (!node.isObject()) {
            throw new KitException("hints.yaml precisa ser um mapa: nome do caso → dica");
        }
        Map<String, String> hints = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> entry : node.properties()) {
            if (!entry.getValue().isTextual() || entry.getValue().textValue().isBlank()) {
                throw new KitException("hints.yaml: a dica de '" + entry.getKey() + "' precisa ser um texto");
            }
            hints.put(entry.getKey(), entry.getValue().textValue().strip());
        }
        return hints;
    }

    private static List<String> entrypoint(JsonNode node) {
        if (!node.isArray() || node.isEmpty()) {
            throw new KitException("kit.yaml: 'entrypoint' precisa ser uma lista de strings");
        }
        List<String> parts = new ArrayList<>();
        for (JsonNode part : node) {
            if (!part.isTextual()) {
                throw new KitException("kit.yaml: 'entrypoint' precisa ser uma lista de strings");
            }
            parts.add(part.textValue());
        }
        return parts;
    }

    private static KitLimits limits(JsonNode node) {
        String ctx = "kit.yaml: limits";
        if (!node.isObject()) {
            throw new KitException(ctx + " precisa ser um mapa");
        }
        List<String> missing = Stream.of("total_timeout_ms", "case_timeout_ms", "memory_mb", "cpus", "pids",
                        "max_output_bytes", "max_submission_bytes", "max_files", "allowed_extensions")
                .filter(key -> !node.hasNonNull(key))
                .toList();
        if (!missing.isEmpty()) {
            throw new KitException(ctx + " sem " + String.join(", ", missing));
        }
        JsonNode extensions = node.get("allowed_extensions");
        if (!extensions.isArray()) {
            throw new KitException(ctx + ".allowed_extensions precisa ser uma lista");
        }
        List<String> allowed = new ArrayList<>();
        extensions.forEach(ext -> allowed.add(ext.asText()));
        return new KitLimits(
                positiveInt(node, "total_timeout_ms", ctx),
                positiveInt(node, "case_timeout_ms", ctx),
                positiveInt(node, "memory_mb", ctx),
                positiveDecimal(node, "cpus", ctx),
                positiveInt(node, "pids", ctx),
                positiveInt(node, "max_output_bytes", ctx),
                positiveInt(node, "max_submission_bytes", ctx),
                positiveInt(node, "max_files", ctx),
                allowed);
    }

    private static List<KitRound> rounds(JsonNode node) {
        if (!node.isArray() || node.isEmpty()) {
            throw new KitException("kit.yaml: 'rounds' precisa ser uma lista não vazia");
        }
        List<KitRound> rounds = new ArrayList<>();
        int expected = 1;
        for (JsonNode item : node) {
            String ctx = "kit.yaml: rodada " + expected;
            if (!item.isObject()) {
                throw new KitException(ctx + " precisa ser um mapa");
            }
            JsonNode number = item.get("number");
            if (number == null || !number.isIntegralNumber() || number.intValue() != expected) {
                throw new KitException("kit.yaml: rodadas precisam ser numeradas 1..N em ordem (achei "
                        + (number == null ? "nada" : number.asText()) + ")");
            }
            rounds.add(new KitRound(
                    expected,
                    text(item, "title", ctx),
                    positiveInt(item, "duration_seconds", ctx),
                    positiveDecimal(item, "weight", ctx)));
            expected++;
        }
        return rounds;
    }

    private static String text(JsonNode node, String key, String ctx) {
        JsonNode value = node.get(key);
        if (value == null || !value.isValueNode() || value.isNull() || value.asText().isBlank()) {
            throw new KitException(ctx + ": '" + key + "' ausente ou vazio");
        }
        return value.asText();
    }

    private static int positiveInt(JsonNode node, String key, String ctx) {
        JsonNode value = node.get(key);
        if (value == null || !value.isIntegralNumber() || !value.canConvertToInt() || value.intValue() <= 0) {
            throw new KitException(ctx + ": '" + key + "' precisa ser um inteiro positivo");
        }
        return value.intValue();
    }

    private static BigDecimal positiveDecimal(JsonNode node, String key, String ctx) {
        JsonNode value = node.get(key);
        if (value == null || !value.isNumber() || value.decimalValue().signum() <= 0) {
            throw new KitException(ctx + ": '" + key + "' precisa ser um número positivo");
        }
        return value.decimalValue();
    }
}
