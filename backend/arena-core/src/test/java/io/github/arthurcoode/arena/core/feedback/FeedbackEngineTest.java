package io.github.arthurcoode.arena.core.feedback;

import io.github.arthurcoode.arena.core.TestSupport;
import io.github.arthurcoode.arena.core.feedback.FeedbackEngine.Visibility;
import io.github.arthurcoode.arena.core.feedback.FeedbackMessage.Type;
import io.github.arthurcoode.arena.core.harness.CaseStatus;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.testcase.TestCase;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.github.arthurcoode.arena.core.harness.CaseStatus.CRASHED;
import static io.github.arthurcoode.arena.core.harness.CaseStatus.FAILED;
import static io.github.arthurcoode.arena.core.harness.CaseStatus.INVALID_OUTPUT;
import static io.github.arthurcoode.arena.core.harness.CaseStatus.PASSED;
import static io.github.arthurcoode.arena.core.harness.CaseStatus.RUNNER_ABORTED;
import static io.github.arthurcoode.arena.core.harness.CaseStatus.TIMEOUT;
import static org.assertj.core.api.Assertions.assertThat;

/** Critério de aceite da Etapa 5: cada categoria de falha gera a mensagem correta (seção 15). */
class FeedbackEngineTest {

    private final FeedbackEngine engine = new FeedbackEngine(
            Map.of("r1_so_espacos", "Lembre de considerar títulos só com espaços."), 2000);

    private static CaseOutcome c(String name, int round, CaseStatus status) {
        return new CaseOutcome(name, round, status);
    }

    private List<FeedbackMessage> hidden(int round, List<CaseOutcome> current, List<CaseOutcome> previous) {
        return engine.explain(round, current, previous, Visibility.HIDDEN, "Traceback: entrada {\"title\": \"segredo\"}");
    }

    private static List<Type> types(List<FeedbackMessage> messages) {
        return messages.stream().map(FeedbackMessage::type).toList();
    }

    @Test
    void tudoPassou() {
        List<FeedbackMessage> messages = hidden(1, List.of(c("a", 1, PASSED), c("b", 1, PASSED)), List.of());
        assertThat(messages).singleElement().satisfies(m -> {
            assertThat(m.type()).isEqualTo(Type.ALL_PASSED);
            assertThat(m.text()).isEqualTo("Todos os casos ocultos da rodada passaram.");
        });
    }

    @Test
    void timeoutCitaOCasoEOLimite() {
        List<FeedbackMessage> messages = hidden(1, List.of(c("r1_loop", 1, TIMEOUT)), List.of());
        assertThat(messages).filteredOn(m -> m.type() == Type.TIMEOUT).singleElement()
                .extracting(FeedbackMessage::text)
                .isEqualTo("O caso `r1_loop` excedeu 2000 ms. Verifique laços sem condição de saída.");
    }

    @Test
    void regressaoQuandoUmCasoQuePassavaNaRodadaAnteriorFalha() {
        List<CaseOutcome> previous = List.of(c("r1_vazio", 1, PASSED), c("r1_ausente", 1, FAILED));
        List<CaseOutcome> current = List.of(c("r1_vazio", 1, FAILED), c("r1_ausente", 1, FAILED), c("r2_filtro", 2, PASSED));

        List<FeedbackMessage> messages = hidden(2, current, previous);

        assertThat(messages).filteredOn(m -> m.type() == Type.REGRESSION).singleElement().satisfies(m -> {
            assertThat(m.caseName()).isEqualTo("r1_vazio");
            assertThat(m.text()).isEqualTo("O caso `r1_vazio`, da rodada 1, passava antes e agora falha: "
                    + "sua mudança quebrou um comportamento anterior.");
        });
    }

    @Test
    void casoDaRodadaAtualQueFalhaNaoERegressao() {
        List<FeedbackMessage> messages = hidden(2, List.of(c("r2_filtro", 2, FAILED)), List.of(c("r2_filtro", 2, PASSED)));
        assertThat(types(messages)).doesNotContain(Type.REGRESSION);
    }

    @Test
    void saidaInvalidaApareceUmaVez() {
        List<FeedbackMessage> messages = hidden(1, List.of(c("a", 1, INVALID_OUTPUT), c("b", 1, INVALID_OUTPUT)), List.of());
        assertThat(messages).filteredOn(m -> m.type() == Type.INVALID_OUTPUT).singleElement()
                .extracting(FeedbackMessage::text)
                .isEqualTo("Seu programa imprimiu algo que não é JSON no stdout. Use stderr para logs.");
    }

    /** ADR 0023: o stderr dos ocultos revelaria as entradas dos casos. */
    @Test
    void crashNosOcultosNuncaMostraOStderr() {
        List<FeedbackMessage> messages = hidden(1, List.of(c("a", 1, CRASHED)), List.of());
        FeedbackMessage crash = messages.stream().filter(m -> m.type() == Type.CRASHED).findFirst().orElseThrow();
        assertThat(crash.text()).startsWith("Seu programa encerrou com erro.").doesNotContain("segredo", "Traceback");
    }

    @Test
    void crashNosPublicosMostraOFinalDoLog() {
        String stderr = "x".repeat(2000) + "\nZeroDivisionError: division by zero";
        List<FeedbackMessage> messages = engine.explain(1, List.of(c("pub", 1, CRASHED)), List.of(), Visibility.PUBLIC, stderr);
        FeedbackMessage crash = messages.getFirst();
        assertThat(crash.text()).startsWith("Seu programa encerrou com erro. Trecho do log: …")
                .endsWith("ZeroDivisionError: division by zero");
        assertThat(crash.text().length()).isLessThan(700);
    }

    @Test
    void avaliacaoInterrompida() {
        List<FeedbackMessage> messages = hidden(1, List.of(c("a", 1, TIMEOUT), c("b", 1, RUNNER_ABORTED)), List.of());
        assertThat(types(messages)).containsExactly(Type.TIMEOUT, Type.RUNNER_ABORTED);
    }

    @Test
    void dicaDoHintsYamlSoParaCasoQueFalhou() {
        List<FeedbackMessage> failed = hidden(1, List.of(c("r1_so_espacos", 1, FAILED)), List.of());
        assertThat(failed).singleElement().satisfies(m -> {
            assertThat(m.type()).isEqualTo(Type.HINT);
            assertThat(m.text()).isEqualTo("Dica para `r1_so_espacos`: Lembre de considerar títulos só com espaços.");
        });
        List<FeedbackMessage> timedOut = hidden(1, List.of(c("r1_so_espacos", 1, TIMEOUT)), List.of());
        assertThat(types(timedOut)).doesNotContain(Type.HINT);
    }

    @Test
    void ordemEstavelPorCategoriaEDepoisPelaOrdemDosCasos() {
        List<CaseOutcome> previous = List.of(c("r1_b", 1, PASSED));
        List<CaseOutcome> current = List.of(c("r1_so_espacos", 1, FAILED), c("r1_b", 1, FAILED),
                c("r2_x", 2, TIMEOUT), c("r2_y", 2, CRASHED), c("r2_z", 2, TIMEOUT));
        List<FeedbackMessage> messages = hidden(2, current, previous);
        assertThat(types(messages)).containsExactly(Type.REGRESSION, Type.TIMEOUT, Type.TIMEOUT, Type.CRASHED, Type.HINT);
        assertThat(messages.get(1).caseName()).isEqualTo("r2_x");
        assertThat(messages.get(2).caseName()).isEqualTo("r2_z");
        assertThat(hidden(2, current, previous)).as("mesma entrada, mesmas mensagens").isEqualTo(messages);
    }

    @Test
    void semCasosSemMensagens() {
        assertThat(hidden(1, List.of(), List.of())).isEmpty();
    }

    @Test
    void oKitRealTemUmaDicaParaCadaCasoOcultoENenhumaSobrando() {
        Kit kit = TestSupport.kit();
        Set<String> hiddenNames = new HashSet<>(kit.hiddenCasesUpTo(kit.lastRound()).stream().map(TestCase::name).toList());
        assertThat(kit.hints().keySet()).containsExactlyInAnyOrderElementsOf(hiddenNames);
    }
}
