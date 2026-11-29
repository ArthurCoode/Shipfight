package io.github.arthurcoode.arena.core.harness;

import java.util.List;

/** Resultado de rodar uma lista de casos contra um programa. */
public record EvaluationResult(List<CaseResult> cases, String stderr) {

    public EvaluationResult {
        cases = List.copyOf(cases);
    }

    public int passed() {
        return (int) cases.stream().filter(CaseResult::passed).count();
    }

    public int total() {
        return cases.size();
    }

    public long slowestCaseMs() {
        return cases.stream().mapToLong(CaseResult::durationMs).max().orElse(0);
    }

    /**
     * O que precisa ser idêntico entre execuções (seção 10.4): nome e status de cada caso.
     * Durações ficam de fora: variam com a carga da máquina e não entram no placar.
     */
    public List<String> signature() {
        return cases.stream().map(result -> result.name() + "=" + result.status()).toList();
    }
}
