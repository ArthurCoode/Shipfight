package io.github.arthurcoode.arena.core.scoring;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.List;

/**
 * Pontuação final (seção 10.1): {@code Σ 100 × weight(r) × passed(r) / total(r)}, arredondada
 * para 2 casas com HALF_UP <b>só no final</b>.
 *
 * <p>Como as parcelas podem ser dízimas, somá-las já divididas exigiria arredondar no meio do
 * caminho. Em vez disso, todas são levadas a um denominador comum (o produto dos totais), os
 * numeradores são somados com aritmética exata e acontece uma única divisão:
 *
 * <pre>
 *   Σ n_r / t_r  =  ( Σ n_r × Π_{s≠r} t_s ) / Π t_s
 * </pre>
 *
 * <p>Resultado: exatamente o mesmo valor que o {@code Fraction} do avaliador Python, em
 * qualquer máquina. Nenhum {@code double} entra na conta.
 */
public final class ScoreCalculator {

    private ScoreCalculator() {
    }

    public static BigDecimal finalScore(Collection<RoundScore> rounds) {
        List<RoundScore> scored = rounds.stream().filter(round -> round.total() > 0).toList();
        if (scored.isEmpty()) {
            return BigDecimal.ZERO.setScale(2);
        }
        BigInteger denominator = BigInteger.ONE;
        for (RoundScore round : scored) {
            denominator = denominator.multiply(BigInteger.valueOf(round.total()));
        }
        BigDecimal numerator = BigDecimal.ZERO;
        for (RoundScore round : scored) {
            BigInteger others = denominator.divide(BigInteger.valueOf(round.total())); // divisão exata
            numerator = numerator.add(round.numerator().multiply(new BigDecimal(others)));
        }
        return numerator.divide(new BigDecimal(denominator), 2, RoundingMode.HALF_UP);
    }
}
