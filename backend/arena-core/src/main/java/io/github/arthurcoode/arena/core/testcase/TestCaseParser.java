package io.github.arthurcoode.arena.core.testcase;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.arthurcoode.arena.core.json.Json;
import io.github.arthurcoode.arena.core.kit.KitException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Lê um arquivo {@code .jsonl}: cada linha não vazia é um caso de teste completo. */
public final class TestCaseParser {

    private TestCaseParser() {
    }

    public static List<TestCase> parse(Path file) {
        if (!Files.isRegularFile(file)) {
            throw new KitException("arquivo de testes não encontrado: " + file);
        }
        String text;
        try {
            text = Files.readString(file); // UTF-8 estrito: byte inválido vira erro, não '?'
        } catch (IOException e) {
            throw new KitException("não foi possível ler " + file + ": " + e.getMessage(), e);
        }

        List<TestCase> cases = new ArrayList<>();
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String raw = stripTrailingCarriageReturns(lines[i]);
            if (raw.isBlank()) {
                continue;
            }
            String origin = file.getFileName() + ":" + (i + 1);
            JsonNode node;
            try {
                node = Json.MAPPER.readTree(raw);
            } catch (JsonProcessingException e) {
                throw new KitException(origin + ": JSON inválido (" + e.getOriginalMessage() + ")", e);
            }
            cases.add(parseCase(node, origin));
        }
        return cases;
    }

    static TestCase parseCase(JsonNode node, String origin) {
        if (node == null || !node.isObject()) {
            throw new KitException(origin + ": cada linha precisa ser um objeto JSON");
        }
        JsonNode name = node.get("name");
        JsonNode round = node.get("round");
        JsonNode steps = node.get("steps");
        if (name == null || !name.isTextual() || name.textValue().isEmpty()) {
            throw new KitException(origin + ": campo 'name' ausente ou vazio");
        }
        if (round == null || !round.isIntegralNumber() || !round.canConvertToInt()) {
            throw new KitException(origin + ": campo 'round' precisa ser inteiro");
        }
        if (steps == null || !steps.isArray() || steps.isEmpty()) {
            throw new KitException(origin + ": campo 'steps' precisa ser uma lista não vazia");
        }

        List<TestCase.Step> parsed = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            int index = i + 1;
            JsonNode step = steps.get(i);
            JsonNode send = step.get("send");
            JsonNode expect = step.get("expect");
            if (!step.isObject() || send == null || !send.isObject() || expect == null || !expect.isObject()) {
                throw new KitException(origin + ": step " + index + " precisa de 'send' e 'expect' (objetos)");
            }
            JsonNode op = send.get("op");
            if (op == null || !op.isTextual()) {
                throw new KitException(origin + ": step " + index + " sem 'op'");
            }
            if (send.has("id")) {
                throw new KitException(origin + ": step " + index + " tem 'id'; o harness numera as mensagens");
            }
            if (op.textValue().equals("reset")) {
                throw new KitException(origin + ": step " + index
                        + " envia 'reset'; o harness já faz isso antes de cada caso");
            }
            parsed.add(new TestCase.Step((ObjectNode) send, (ObjectNode) expect));
        }
        return new TestCase(name.textValue(), round.intValue(), parsed, origin);
    }

    private static String stripTrailingCarriageReturns(String line) {
        int end = line.length();
        while (end > 0 && line.charAt(end - 1) == '\r') {
            end--;
        }
        return line.substring(0, end);
    }
}
