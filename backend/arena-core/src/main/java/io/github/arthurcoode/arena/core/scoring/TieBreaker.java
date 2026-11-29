package io.github.arthurcoode.arena.core.scoring;

import io.github.arthurcoode.arena.core.kit.KitRound;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Decide o vencedor entre dois jogadores (seção 10.2):
 * <ol>
 *   <li>maior pontuação final (o valor arredondado, o mesmo que o jogador vê);</li>
 *   <li>maior pontuação na última rodada (exata, sem arredondar);</li>
 *   <li>menor soma dos tempos de submissão;</li>
 *   <li>empate.</li>
 * </ol>
 */
public final class TieBreaker {

    private TieBreaker() {
    }

    /**
     * @param lastRound          resultado da última rodada ({@code null} = sem submissão)
     * @param submissionSeconds  soma, por rodada, dos segundos entre o início da rodada e a
     *                           última submissão válida (ver {@link #submissionSeconds})
     */
    public record PlayerResult(BigDecimal finalScore, RoundScore lastRound, long submissionSeconds) {
    }

    public enum Winner { FIRST, SECOND, DRAW }

    public enum Criterion { FINAL_SCORE, LAST_ROUND_SCORE, SUBMISSION_TIME, NONE }

    public record Outcome(Winner winner, Criterion decidedBy) {
    }

    public static Outcome decide(PlayerResult first, PlayerResult second) {
        int byScore = first.finalScore().compareTo(second.finalScore());
        if (byScore != 0) {
            return new Outcome(byScore > 0 ? Winner.FIRST : Winner.SECOND, Criterion.FINAL_SCORE);
        }
        int byLastRound = lastRoundOf(first).compareExact(lastRoundOf(second));
        if (byLastRound != 0) {
            return new Outcome(byLastRound > 0 ? Winner.FIRST : Winner.SECOND, Criterion.LAST_ROUND_SCORE);
        }
        int byTime = Long.compare(first.submissionSeconds(), second.submissionSeconds());
        if (byTime != 0) {
            return new Outcome(byTime < 0 ? Winner.FIRST : Winner.SECOND, Criterion.SUBMISSION_TIME);
        }
        return new Outcome(Winner.DRAW, Criterion.NONE);
    }

    /**
     * Soma dos tempos de submissão. Rodada sem submissão válida soma a duração inteira da
     * rodada (ADR 0020): não submeter nunca pode ser "mais rápido" que submeter.
     */
    public static long submissionSeconds(List<KitRound> rounds, Map<Integer, Long> secondsByRound) {
        long sum = 0;
        for (KitRound round : rounds) {
            sum += secondsByRound.getOrDefault(round.number(), (long) round.durationSeconds());
        }
        return sum;
    }

    private static RoundScore lastRoundOf(PlayerResult player) {
        return player.lastRound() != null
                ? player.lastRound()
                : RoundScore.noSubmission(0, BigDecimal.ONE);
    }
}
