package io.github.arthurcoode.arena.core.scoring;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScoreCalculatorTest {

    private static final BigDecimal ONE = new BigDecimal("1.0");
    private static final BigDecimal ONE_AND_HALF = new BigDecimal("1.5");

    @Test
    void pontuacaoMaximaDoKitE350() {
        BigDecimal score = ScoreCalculator.finalScore(List.of(
                new RoundScore(1, ONE, 6, 6),
                new RoundScore(2, ONE, 14, 14),
                new RoundScore(3, ONE_AND_HALF, 26, 26)));
        assertThat(score).isEqualTo(new BigDecimal("350.00"));
    }

    @Test
    void mesmoValorQueOAvaliadorPython() {
        // Só a rodada 1 resolvida: 100 + 100×7/14 + 150×7/26 = 190,3846... → 190,38.
        BigDecimal score = ScoreCalculator.finalScore(List.of(
                new RoundScore(1, ONE, 6, 6),
                new RoundScore(2, ONE, 7, 14),
                new RoundScore(3, ONE_AND_HALF, 7, 26)));
        assertThat(score).isEqualTo(new BigDecimal("190.38"));
    }

    @Test
    void arredondaSoNoFinal() {
        // 100×1/3 + 100×1/6 = 50 exatos. Arredondando cada parcela antes (33,33 + 16,67) daria
        // 50,00 também, mas com 3 parcelas de 1/3 dá 99,99 em vez de 100,00.
        BigDecimal score = ScoreCalculator.finalScore(List.of(
                new RoundScore(1, ONE, 1, 3),
                new RoundScore(2, ONE, 1, 3),
                new RoundScore(3, ONE, 1, 3)));
        assertThat(score).isEqualTo(new BigDecimal("100.00"));

        BigDecimal roundedEachTime = new RoundScore(1, ONE, 1, 3).displayPoints().multiply(BigDecimal.valueOf(3));
        assertThat(roundedEachTime).isEqualTo(new BigDecimal("99.99"));
    }

    @Test
    void usaHalfUp() {
        BigDecimal score = ScoreCalculator.finalScore(List.of(new RoundScore(1, new BigDecimal("0.01"), 5, 8)));
        // 100 × 0,01 × 5/8 = 0,625 → HALF_UP → 0,63 (HALF_EVEN daria 0,62).
        assertThat(score).isEqualTo(new BigDecimal("0.63"));
    }

    @Test
    void rodadaSemSubmissaoValeZero() {
        BigDecimal score = ScoreCalculator.finalScore(List.of(
                new RoundScore(1, ONE, 6, 6),
                RoundScore.noSubmission(2, ONE),
                RoundScore.noSubmission(3, ONE_AND_HALF)));
        assertThat(score).isEqualTo(new BigDecimal("100.00"));
        assertThat(ScoreCalculator.finalScore(List.of())).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    void submissaoComTudoFalhandoValeZero() {
        assertThat(ScoreCalculator.finalScore(List.of(new RoundScore(1, ONE, 0, 6))))
                .isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    void displayPointsDeUmaRodada() {
        assertThat(new RoundScore(3, ONE_AND_HALF, 7, 26).displayPoints()).isEqualTo(new BigDecimal("40.38"));
        assertThat(RoundScore.noSubmission(1, ONE).displayPoints()).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    void rejeitaValoresInvalidos() {
        assertThatThrownBy(() -> new RoundScore(1, ONE, 7, 6)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RoundScore(1, BigDecimal.ZERO, 1, 6)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void compareExactNaoArredonda() {
        // 1/3 e 33333/100000 mostram 33,33 nos dois, mas 1/3 é maior.
        RoundScore third = new RoundScore(1, ONE, 1, 3);
        RoundScore almost = new RoundScore(1, ONE, 33333, 100000);
        assertThat(third.displayPoints()).isEqualTo(almost.displayPoints());
        assertThat(third.compareExact(almost)).isPositive();
        assertThat(RoundScore.noSubmission(1, ONE).compareExact(new RoundScore(1, ONE, 0, 6))).isZero();
    }
}
