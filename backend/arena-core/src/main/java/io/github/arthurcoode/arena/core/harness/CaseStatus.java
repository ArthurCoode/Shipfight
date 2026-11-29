package io.github.arthurcoode.arena.core.harness;

/** Resultado de um caso de teste (seção 8.4). */
public enum CaseStatus {
    PASSED,
    /** Respondeu, mas diferente do esperado. O processo continua confiável. */
    FAILED,
    TIMEOUT,
    /** O processo morreu. */
    CRASHED,
    /** Saída que não é JSON, grande demais ou com id trocado. */
    INVALID_OUTPUT,
    /** Não chegou a rodar: limite de reinícios ou tempo total esgotado. */
    RUNNER_ABORTED;

    /**
     * Depois destas falhas o processo está num estado desconhecido (pode ter respostas
     * atrasadas no pipe, estar travado...). Por isso ele é destruído e outro sobe.
     */
    public boolean requiresRestart() {
        return this == TIMEOUT || this == CRASHED || this == INVALID_OUTPUT;
    }
}
