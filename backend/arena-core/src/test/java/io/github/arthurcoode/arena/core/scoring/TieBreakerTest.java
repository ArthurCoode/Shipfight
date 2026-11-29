package io.github.arthurcoode.arena.core.scoring;

import io.github.arthurcoode.arena.core.kit.KitRound;
import io.github.arthurcoode.arena.core.scoring.TieBreaker.Criterion;
import io.github.arthurcoode.arena.core.scoring.TieBreaker.PlayerResult;
import io.github.arthurcoode.arena.core.scoring.TieBreaker.Winner;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TieBreakerTest {

    private static final BigDecimal W3 = new BigDecimal("1.5");

    private static PlayerResult player(String score, int round3Passed, long seconds) {
        return new PlayerResult(new BigDecimal(score), new RoundScore(3, W3, round3Passed, 26), seconds);
    }

    @Test
    void maiorPontuacaoFinalVence() {
        var outcome = TieBreaker.decide(player("200.00", 10, 900), player("190.38", 20, 100));
        assertThat(outcome.winner()).isEqualTo(Winner.FIRST);
        assertThat(outcome.decidedBy()).isEqualTo(Criterion.FINAL_SCORE);
    }

    @Test
    void empateNoFinalDecidePelaUltimaRodada() {
        var outcome = TieBreaker.decide(player("200.00", 10, 100), player("200.00", 12, 900));
        assertThat(outcome.winner()).isEqualTo(Winner.SECOND);
        assertThat(outcome.decidedBy()).isEqualTo(Criterion.LAST_ROUND_SCORE);
    }

    @Test
    void depoisPeloMenorTempo() {
        var outcome = TieBreaker.decide(player("200.00", 10, 800), player("200.00", 10, 801));
        assertThat(outcome.winner()).isEqualTo(Winner.FIRST);
        assertThat(outcome.decidedBy()).isEqualTo(Criterion.SUBMISSION_TIME);
    }

    @Test
    void tudoIgualEEmpate() {
        var outcome = TieBreaker.decide(player("200.00", 10, 800), player("200.00", 10, 800));
        assertThat(outcome.winner()).isEqualTo(Winner.DRAW);
        assertThat(outcome.decidedBy()).isEqualTo(Criterion.NONE);
    }

    @Test
    void semSubmissaoNaUltimaRodadaPerdeParaQuemSubmeteu() {
        var semUltima = new PlayerResult(new BigDecimal("100.00"), null, 100);
        var comUltima = new PlayerResult(new BigDecimal("100.00"), new RoundScore(3, W3, 1, 26), 3000);
        assertThat(TieBreaker.decide(semUltima, comUltima).winner()).isEqualTo(Winner.SECOND);
    }

    @Test
    void rodadaSemSubmissaoSomaADuracaoInteira() {
        List<KitRound> rounds = List.of(
                new KitRound(1, "R1", 900, BigDecimal.ONE),
                new KitRound(2, "R2", 900, BigDecimal.ONE),
                new KitRound(3, "R3", 1200, W3));
        assertThat(TieBreaker.submissionSeconds(rounds, Map.of(1, 300L, 3, 600L))).isEqualTo(300 + 900 + 600);
        assertThat(TieBreaker.submissionSeconds(rounds, Map.of())).isEqualTo(3000);
    }
}
