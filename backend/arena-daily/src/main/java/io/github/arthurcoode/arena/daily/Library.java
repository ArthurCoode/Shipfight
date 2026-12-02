package io.github.arthurcoode.arena.daily;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Os modelos de cada faixa, com seus temas e parâmetros sorteáveis. */
public final class Library {

    public static final List<String> TIERS = List.of("JUNIOR", "PLENO", "SENIOR");

    /** Um modelo ainda sem tema. */
    public record Template(String text, List<Map<String, String>> variants, Map<String, List<String>> params) {

        /** Número de versões distintas que este modelo produz. */
        public long combinations() {
            return params.values().stream().mapToLong(List::size).reduce(variants.size(), (a, b) -> a * b);
        }

        public Model build(int variant, Random random) {
            Map<String, String> values = new LinkedHashMap<>(variants.get(variant));
            params.forEach((name, options) -> values.put(name, options.get(random.nextInt(options.size()))));
            String out = text;
            for (Map.Entry<String, String> value : values.entrySet()) {
                out = out.replace("{" + value.getKey() + "}", value.getValue());
            }
            return Model.parse(out);
        }
    }

    private Library() {
    }

    public static List<Template> of(String tier) {
        List<Template> out = new ArrayList<>();
        for (String block : resource("/models/" + tier.toLowerCase() + ".arena").split("\n====\\s*\n")) {
            List<Map<String, String>> variants = new ArrayList<>();
            Map<String, List<String>> params = new LinkedHashMap<>();
            StringBuilder text = new StringBuilder();
            for (String line : block.split("\n")) {
                String[] words = line.strip().split("\\s+");
                if (words[0].equals("@variant")) {
                    Map<String, String> variant = new LinkedHashMap<>();
                    for (int i = 1; i < words.length; i++) {
                        String[] pair = words[i].split("=", 2);
                        variant.put(pair[0], pair[1].replace('_', ' '));
                    }
                    variants.add(variant);
                } else if (words[0].equals("@param")) {
                    params.put(words[1], List.of(words).subList(2, words.length));
                } else {
                    text.append(line).append('\n');
                }
            }
            out.add(new Template(text.toString(), variants, params));
        }
        return out;
    }

    static String resource(String path) {
        try (InputStream in = Library.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("recurso ausente: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
