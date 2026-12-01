package io.github.arthurcoode.arena.core.match;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static io.github.arthurcoode.arena.core.match.MatchEvent.ABANDON;
import static io.github.arthurcoode.arena.core.match.MatchEvent.EVALUATION_COMPLETED;
import static io.github.arthurcoode.arena.core.match.MatchEvent.EVALUATION_TIMED_OUT;
import static io.github.arthurcoode.arena.core.match.MatchEvent.ROUND_DEADLINE_REACHED;
import static io.github.arthurcoode.arena.core.match.MatchEvent.START;
import static io.github.arthurcoode.arena.core.match.MatchState.ABANDONED;
import static io.github.arthurcoode.arena.core.match.MatchState.CREATED;
import static io.github.arthurcoode.arena.core.match.MatchState.FINISHED;
import static io.github.arthurcoode.arena.core.match.MatchState.ROUND_ACTIVE;
import static io.github.arthurcoode.arena.core.match.MatchState.ROUND_EVALUATING;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MatchStatusTest {

    private static MatchStatus status(MatchState state, int round) {
        return new MatchStatus(state, round, 3);
    }

    @Test
    void partidaCompletaDe3Rodadas() {
        MatchStatus status = MatchStatus.created(3);
        status = status.transition(START);
        assertThat(status).isEqualTo(status(ROUND_ACTIVE, 1));
        for (int round = 1; round <= 3; round++) {
            status = status.transition(ROUND_DEADLINE_REACHED);
            assertThat(status).isEqualTo(status(ROUND_EVALUATING, round));
            status = status.transition(EVALUATION_COMPLETED);
        }
        assertThat(status).isEqualTo(status(FINISHED, 3));
        assertThat(status.state().isTerminal()).isTrue();
    }

    @Test
    void prazoDeAvaliacaoVencidoTambemAvanca() {
        assertThat(status(ROUND_EVALUATING, 1).transition(EVALUATION_TIMED_OUT)).isEqualTo(status(ROUND_ACTIVE, 2));
        assertThat(status(ROUND_EVALUATING, 3).transition(EVALUATION_TIMED_OUT)).isEqualTo(status(FINISHED, 3));
    }

    @Test
    void abandonoDeEstadosAtivosMantemARodada() {
        assertThat(status(ROUND_ACTIVE, 2).transition(ABANDON)).isEqualTo(status(ABANDONED, 2));
        assertThat(status(ROUND_EVALUATING, 3).transition(ABANDON)).isEqualTo(status(ABANDONED, 3));
    }

    @Test
    void salaCanceladaAntesDeComecar() {
        assertThat(MatchStatus.created(3).transition(ABANDON)).isEqualTo(status(ABANDONED, 0));
    }

    @Test
    void transicaoNaoAlteraOStatusOriginal() {
        MatchStatus created = MatchStatus.created(3);
        created.transition(START);
        assertThat(created.state()).isEqualTo(CREATED);
    }

    @ParameterizedTest
    @EnumSource(MatchEvent.class)
    void estadosTerminaisNaoAceitamNenhumEvento(MatchEvent event) {
        assertThatThrownBy(() -> status(FINISHED, 3).transition(event)).isInstanceOf(InvalidTransitionException.class);
        assertThatThrownBy(() -> status(ABANDONED, 1).transition(event)).isInstanceOf(InvalidTransitionException.class);
    }

    @ParameterizedTest
    @EnumSource(value = MatchEvent.class, names = {"START", "ABANDON"}, mode = EnumSource.Mode.EXCLUDE)
    void criadaSoAceitaStartECancelamento(MatchEvent event) {
        assertThatThrownBy(() -> MatchStatus.created(3).transition(event))
                .isInstanceOf(InvalidTransitionException.class);
    }

    @Test
    void transicoesInvalidasPrincipais() {
        // Iniciar duas vezes, avaliar sem o prazo ter vencido, prazo vencer duas vezes.
        assertThatThrownBy(() -> status(ROUND_ACTIVE, 1).transition(START))
                .isInstanceOf(InvalidTransitionException.class)
                .hasMessageContaining("START em ROUND_ACTIVE(1)");
        assertThatThrownBy(() -> status(ROUND_ACTIVE, 1).transition(EVALUATION_COMPLETED))
                .isInstanceOf(InvalidTransitionException.class);
        assertThatThrownBy(() -> status(ROUND_EVALUATING, 1).transition(ROUND_DEADLINE_REACHED))
                .isInstanceOf(InvalidTransitionException.class);
    }

    @Test
    void rejeitaStatusInconsistente() {
        assertThatThrownBy(() -> new MatchStatus(CREATED, 1, 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MatchStatus(ROUND_ACTIVE, 4, 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MatchStatus(ROUND_ACTIVE, 0, 3)).isInstanceOf(IllegalArgumentException.class);
    }
}
