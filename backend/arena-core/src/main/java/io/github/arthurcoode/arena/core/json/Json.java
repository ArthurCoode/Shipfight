package io.github.arthurcoode.arena.core.json;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;

/** ObjectMapper compartilhado, configurado para ser tão estrito quanto o json.loads do Python. */
public final class Json {

    /**
     * FAIL_ON_TRAILING_TOKENS: sem isso, o Jackson aceita {@code {"ok":true} lixo} e ignora o
     * resto. O avaliador Python rejeita; os dois precisam se comportar igual.
     */
    public static final ObjectMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private static final int COMPACT_LIMIT = 300;

    private Json() {
    }

    public static String write(JsonNode node) {
        try {
            return MAPPER.writeValueAsString(node);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("falha ao serializar JSON", e);
        }
    }

    /** Versão curta para mensagens de diagnóstico. */
    public static String compact(JsonNode node) {
        String text = write(node);
        return text.length() <= COMPACT_LIMIT ? text : text.substring(0, COMPACT_LIMIT) + "…";
    }
}
