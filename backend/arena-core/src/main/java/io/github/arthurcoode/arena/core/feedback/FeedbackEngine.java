package io.github.arthurcoode.arena.core.feedback;

import io.github.arthurcoode.arena.core.feedback.FeedbackMessage.Type;
import io.github.arthurcoode.arena.core.harness.CaseStatus;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Feedback explicativo gerado por REGRAS + templates (seção 15). Nenhuma IA: a mesma avaliação
 * gera sempre as mesmas mensagens, na mesma ordem.
 *
 * <table>
 *   <caption>Regras</caption>
 *   <tr><th>Situação</th><th>Mensagem</th></tr>
 *   <tr><td>tudo passou</td><td>todos os casos passaram</td></tr>
 *   <tr><td>passava na rodada anterior e falha agora</td><td>regressão (um por caso)</td></tr>
 *   <tr><td>TIMEOUT</td><td>excedeu X ms (um por caso)</td></tr>
 *   <tr><td>INVALID_OUTPUT</td><td>algo que não é JSON no stdout (uma vez)</td></tr>
 *   <tr><td>CRASHED</td><td>encerrou com erro (uma vez). Trecho do log SÓ nos testes públicos (ADR 0023)</td></tr>
 *   <tr><td>RUNNER_ABORTED</td><td>avaliação interrompida (uma vez)</td></tr>
 *   <tr><td>FAILED com dica no hints.yaml</td><td>a dica (um por caso)</td></tr>
 * </table>
 */
public final class FeedbackEngine {

    /** Quanto do stderr aparece num CRASHED de teste PÚBLICO. */
    static final int STDERR_EXCERPT_CHARS = 600;

    /** Testes ocultos (pontuam) ou públicos (o jogador vê tudo). Muda o que pode ser mostrado. */
    public enum Visibility { HIDDEN, PUBLIC }

    private final Map<String, String> hints;
    private final int caseTimeoutMs;

    public FeedbackEngine(Map<String, String> hints, int caseTimeoutMs) {
        this.hints = Map.copyOf(hints);
        this.caseTimeoutMs = caseTimeoutMs;
    }

    /**
     * @param round      rodada avaliada (os casos são cumulativos: 1..round)
     * @param current    resultado desta avaliação, na ordem de execução
     * @param previous   a avaliação que valeu na rodada anterior (vazia na rodada 1 ou sem submissão)
     * @param stderr     usado só com {@link Visibility#PUBLIC}; ignorado nos ocultos
     */
    public List<FeedbackMessage> explain(int round, List<CaseOutcome> current, List<CaseOutcome> previous,
                                         Visibility visibility, String stderr) {
        List<FeedbackMessage> messages = new ArrayList<>();
        if (current.isEmpty()) {
            return messages;
        }
        if (current.stream().allMatch(CaseOutcome::passed)) {
            messages.add(new FeedbackMessage(Type.ALL_PASSED, null, null, visibility == Visibility.HIDDEN
                    ? "Todos os casos ocultos da rodada passaram."
                    : "Todos os testes públicos passaram."));
            return messages;
        }

        // Regressão: caso de uma rodada ANTERIOR que passava na avaliação que valeu antes e agora falha.
        Set<String> passedBefore = new HashSet<>();
        previous.stream().filter(CaseOutcome::passed).forEach(c -> passedBefore.add(c.name()));
        Set<String> regressions = new HashSet<>();
        for (CaseOutcome c : current) {
            if (!c.passed() && c.round() < round && passedBefore.contains(c.name())) {
                regressions.add(c.name());
                messages.add(new FeedbackMessage(Type.REGRESSION, c.name(), c.round(), "O caso `" + c.name()
                        + "`, da rodada " + c.round() + ", passava antes e agora falha: sua mudança quebrou um "
                        + "comportamento anterior."));
            }
        }

        for (CaseOutcome c : current) {
            if (c.status() == CaseStatus.TIMEOUT) {
                messages.add(new FeedbackMessage(Type.TIMEOUT, c.name(), c.round(), "O caso `" + c.name()
                        + "` excedeu " + caseTimeoutMs + " ms. Verifique laços sem condição de saída."));
            }
        }

        if (any(current, CaseStatus.INVALID_OUTPUT)) {
            messages.add(new FeedbackMessage(Type.INVALID_OUTPUT, null, null,
                    "Seu programa imprimiu algo que não é JSON no stdout. Use stderr para logs."));
        }

        if (any(current, CaseStatus.CRASHED)) {
            String text = "Seu programa encerrou com erro.";
            if (visibility == Visibility.PUBLIC && stderr != null && !stderr.isBlank()) {
                text += " Trecho do log: " + tail(stderr.strip());
            } else if (visibility == Visibility.HIDDEN) {
                // ADR 0023: o stderr dos ocultos revelaria as entradas dos casos.
                text += " Rode os testes públicos localmente para ver o erro completo.";
            }
            messages.add(new FeedbackMessage(Type.CRASHED, null, null, text));
        }

        if (any(current, CaseStatus.RUNNER_ABORTED)) {
            messages.add(new FeedbackMessage(Type.RUNNER_ABORTED, null, null, "Parte dos casos não chegou a rodar: "
                    + "a avaliação foi interrompida por excesso de travamentos ou pelo tempo total."));
        }

        for (CaseOutcome c : current) {
            String hint = hints.get(c.name());
            if (c.status() == CaseStatus.FAILED && hint != null && !regressions.contains(c.name())) {
                messages.add(new FeedbackMessage(Type.HINT, c.name(), c.round(), "Dica para `" + c.name() + "`: " + hint));
            }
        }

        messages.sort(Comparator.comparing(FeedbackMessage::type)); // estável: mantém a ordem dos casos
        return messages;
    }

    private static boolean any(List<CaseOutcome> cases, CaseStatus status) {
        return cases.stream().anyMatch(c -> c.status() == status);
    }

    private static String tail(String text) {
        return text.length() <= STDERR_EXCERPT_CHARS ? text : "…" + text.substring(text.length() - STDERR_EXCERPT_CHARS);
    }
}
