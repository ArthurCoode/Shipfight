package io.github.arthurcoode.arena.core.scoring;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Resultado de uma rodada: quantos testes ocultos (cumulativos) passaram, com o peso da rodada.
 *
 * <p>Os pontos exatos são {@code 100 × weight × passed / total}, frequentemente uma dízima
 * (ex.: 150 × 7/26). Por isso esta classe guarda os componentes e não um BigDecimal já
 * dividido: quem soma é o {@link ScoreCalculator}, que arredonda uma única vez.
 */
public record RoundScore(int round, BigDecimal weight, int passed, int total) {

    static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    public RoundScore {
        if (weight == null || weight.signum() <= 0) {
            throw new IllegalArgumentException("weight precisa ser positivo");
        }
        if (total < 0 || passed < 0 || passed > total) {
            throw new IllegalArgumentException("passed/total inválidos: " + passed + "/" + total);
        }
    }

    /** Rodada sem submissão válida: 0 pontos (seção 10.1). */
    public static RoundScore noSubmission(int round, BigDecimal weight) {
        return new RoundScore(round, weight, 0, 0);
    }

    /** Numerador exato dos pontos: {@code 100 × weight × passed} (o denominador é {@code total}). */
    BigDecimal numerator() {
        return HUNDRED.multiply(weight).multiply(BigDecimal.valueOf(passed));
    }

    /** Pontos com 2 casas, SÓ para exibição. Nunca some este valor: use {@link ScoreCalculator}. */
    public BigDecimal displayPoints() {
        if (total == 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return numerator().divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
    }

    /** Compara os pontos exatos (sem arredondar) por multiplicação cruzada. */
    public int compareExact(RoundScore other) {
        // a/b comparado com c/d  ⇔  a×d comparado com c×b (b, d > 0). Sem submissão = 0/1.
        BigDecimal mine = numerator().multiply(BigDecimal.valueOf(other.denominator()));
        BigDecimal theirs = other.numerator().multiply(BigDecimal.valueOf(denominator()));
        return mine.compareTo(theirs);
    }

    private int denominator() {
        return total == 0 ? 1 : total;
    }
}
