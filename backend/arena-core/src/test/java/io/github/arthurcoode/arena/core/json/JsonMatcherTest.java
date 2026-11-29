package io.github.arthurcoode.arena.core.json;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JsonMatcherTest {

    private static JsonNode json(String text) throws Exception {
        return Json.MAPPER.readTree(text);
    }

    private static boolean matches(String expected, String actual) throws Exception {
        return JsonMatcher.matches(json(expected), json(actual));
    }

    @Test
    void objetoIgnoraChavesExtrasNaResposta() throws Exception {
        assertThat(matches("{\"ok\": true}", "{\"id\": 3, \"ok\": true, \"data\": {}}")).isTrue();
    }

    @Test
    void objetoExigeTodasAsChavesEsperadas() throws Exception {
        assertThat(matches("{\"ok\": true, \"data\": {}}", "{\"ok\": true}")).isFalse();
    }

    @Test
    void objetoAninhadoCasaRecursivamente() throws Exception {
        assertThat(matches("{\"data\": {\"id\": 1}}", "{\"data\": {\"id\": 1, \"title\": \"a\"}}")).isTrue();
        assertThat(matches("{\"data\": {\"id\": 1}}", "{\"data\": {\"id\": 2}}")).isFalse();
    }

    @Test
    void listaExigeMesmoTamanhoEMesmaOrdem() throws Exception {
        assertThat(matches("[{\"id\": 1}, {\"id\": 2}]", "[{\"id\": 1, \"x\": 0}, {\"id\": 2}]")).isTrue();
        assertThat(matches("[{\"id\": 1}, {\"id\": 2}]", "[{\"id\": 2}, {\"id\": 1}]")).isFalse();
        assertThat(matches("[{\"id\": 1}]", "[{\"id\": 1}, {\"id\": 2}]")).isFalse();
        assertThat(matches("[]", "[]")).isTrue();
    }

    @ParameterizedTest(name = "{0} vs {1} -> {2}")
    @CsvSource(delimiter = '|', value = {
            "1      | 1.0    | true",
            "1      | 1      | true",
            "1      | 2      | false",
            "1      | true   | false",
            "true   | 1      | false",
            "true   | true   | true",
            "null   | null   | true",
            "null   | 0      | false",
            "\"a\"  | \"a\"  | true",
            "\"a\"  | \"A\"  | false",
            "\"1\"  | 1      | false",
    })
    void escalares(String expected, String actual, boolean result) throws Exception {
        assertThat(matches(expected, actual)).isEqualTo(result);
    }

    @Test
    void parserRejeitaLixoDepoisDoJson() {
        // Mesmo comportamento do json.loads do Python.
        assertThatThrownBy(() -> json("{\"ok\": true} lixo")).isInstanceOf(Exception.class);
    }
}
