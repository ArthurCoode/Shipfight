package io.github.arthurcoode.arena.core.json;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;

/**
 * Compara a resposta do programa com o {@code expect} do caso de teste (seção 8.3 / ADR 0019).
 *
 * <ul>
 *   <li>Objeto: toda chave de {@code expected} existe em {@code actual} e casa recursivamente.
 *       Chaves extras são ignoradas.</li>
 *   <li>Lista: mesmo tamanho, mesma ordem, elemento a elemento.</li>
 *   <li>Número: por valor ({@code 1} casa com {@code 1.0}).</li>
 *   <li>String, booleano e null: igualdade exata.</li>
 * </ul>
 */
public final class JsonMatcher {

    private JsonMatcher() {
    }

    public static boolean matches(JsonNode expected, JsonNode actual) {
        if (actual == null || actual.isMissingNode()) {
            return false;
        }
        if (expected.isObject()) {
            if (!actual.isObject()) {
                return false;
            }
            for (Map.Entry<String, JsonNode> field : expected.properties()) {
                if (!actual.has(field.getKey()) || !matches(field.getValue(), actual.get(field.getKey()))) {
                    return false;
                }
            }
            return true;
        }
        if (expected.isArray()) {
            if (!actual.isArray() || actual.size() != expected.size()) {
                return false;
            }
            for (int i = 0; i < expected.size(); i++) {
                if (!matches(expected.get(i), actual.get(i))) {
                    return false;
                }
            }
            return true;
        }
        if (expected.isBoolean()) {
            return actual.isBoolean() && actual.booleanValue() == expected.booleanValue();
        }
        if (expected.isNull()) {
            return actual.isNull();
        }
        if (expected.isNumber()) {
            return actual.isNumber() && numericEquals(expected, actual);
        }
        if (expected.isTextual()) {
            return actual.isTextual() && actual.textValue().equals(expected.textValue());
        }
        return expected.equals(actual);
    }

    /** Igualdade numérica com a mesma semântica do Python: inteiros exatos, decimais como double. */
    public static boolean numericEquals(JsonNode a, JsonNode b) {
        if (a.isIntegralNumber() && b.isIntegralNumber()) {
            return a.bigIntegerValue().equals(b.bigIntegerValue());
        }
        return a.doubleValue() == b.doubleValue();
    }
}
