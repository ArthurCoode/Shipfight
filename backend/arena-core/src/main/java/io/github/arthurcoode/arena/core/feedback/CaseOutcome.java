package io.github.arthurcoode.arena.core.feedback;

import io.github.arthurcoode.arena.core.harness.CaseResult;
import io.github.arthurcoode.arena.core.harness.CaseStatus;

/**
 * O que o motor de feedback pode saber de um caso: nome, rodada e status. Nada mais.
 *
 * <p>De propósito NÃO é o {@link CaseResult}: aquele carrega o {@code detail} (enviado, esperado,
 * recebido). Recebendo só isto, o motor não tem como vazar o conteúdo de um teste oculto, nem
 * por engano (seção 11.5).
 */
public record CaseOutcome(String name, int round, CaseStatus status) {

    public static CaseOutcome of(CaseResult result) {
        return new CaseOutcome(result.name(), result.round(), result.status());
    }

    public boolean passed() {
        return status == CaseStatus.PASSED;
    }
}
