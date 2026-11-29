package io.github.arthurcoode.arena.core.testcase;

import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;

/**
 * Um caso de teste: uma sequência de comandos com as respostas esperadas (seção 8.2).
 *
 * @param origin "arquivo:linha" de onde o caso veio, para mensagens de erro
 */
public record TestCase(String name, int round, List<Step> steps, String origin) {

    public TestCase {
        steps = List.copyOf(steps);
    }

    /** Um comando enviado ao programa e o que se espera da resposta. */
    public record Step(ObjectNode send, ObjectNode expect) {
    }
}
