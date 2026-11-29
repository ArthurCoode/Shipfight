package io.github.arthurcoode.arena.cli;

import io.github.arthurcoode.arena.core.harness.CaseResult;

import java.io.PrintWriter;
import java.util.List;

/** Formatação de saída no mesmo layout do avaliador Python. */
final class Output {

    private Output() {
    }

    /** Só nome e status: o detalhe (esperado/recebido) revelaria os testes ocultos (seção 11.5). */
    static void printResults(PrintWriter out, List<CaseResult> results) {
        int width = results.stream().mapToInt(result -> result.name().length()).max().orElse(10);
        for (CaseResult result : results) {
            out.printf("  %-15s %-" + width + "s  r%d  %5d ms%n",
                    result.status(), result.name(), result.round(), result.durationMs());
        }
    }
}
