package io.github.arthurcoode.arena.core.harness;

/**
 * @param detail diagnóstico da falha (enviado/esperado/recebido). Contém dados dos testes,
 *               então NUNCA deve ser mostrado ao jogador quando o caso é oculto (seção 11.5).
 */
public record CaseResult(String name, int round, CaseStatus status, long durationMs, String detail) {

    public boolean passed() {
        return status == CaseStatus.PASSED;
    }
}
