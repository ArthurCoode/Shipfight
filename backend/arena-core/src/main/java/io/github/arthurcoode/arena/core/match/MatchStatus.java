package io.github.arthurcoode.arena.core.match;

/**
 * Máquina de estados explícita da partida (seção 12.1).
 *
 * <pre>
 * CREATED ─START─▶ ROUND_ACTIVE(1) ─prazo─▶ ROUND_EVALUATING(1) ─avaliação─▶ ROUND_ACTIVE(2) ...
 *                                    ... ROUND_EVALUATING(N) ─avaliação─▶ FINISHED
 * CREATED / ROUND_ACTIVE / ROUND_EVALUATING ─ABANDON─▶ ABANDONED
 * </pre>
 *
 * <p>É um valor imutável: {@link #transition} devolve um <em>novo</em> status e nunca altera o
 * atual. Assim a regra fica testável sem banco, e a Etapa 3 só precisa persistir o resultado
 * (com {@code @Version} para que duas execuções do agendador não avancem a mesma partida duas
 * vezes).
 *
 * @param currentRound 0 em CREATED e em ABANDONED sem ter começado; 1..totalRounds nos demais
 */
public record MatchStatus(MatchState state, int currentRound, int totalRounds) {

    public MatchStatus {
        if (state == null) {
            throw new IllegalArgumentException("state é obrigatório");
        }
        if (totalRounds < 1) {
            throw new IllegalArgumentException("totalRounds precisa ser >= 1");
        }
        boolean valid = switch (state) {
            case CREATED -> currentRound == 0;
            case ABANDONED -> currentRound >= 0 && currentRound <= totalRounds; // 0 = cancelada antes de começar
            default -> currentRound >= 1 && currentRound <= totalRounds;
        };
        if (!valid) {
            throw new IllegalArgumentException("rodada " + currentRound + " inválida para " + state);
        }
    }

    public static MatchStatus created(int totalRounds) {
        return new MatchStatus(MatchState.CREATED, 0, totalRounds);
    }

    public MatchStatus transition(MatchEvent event) {
        return switch (state) {
            case CREATED -> switch (event) {
                case START -> new MatchStatus(MatchState.ROUND_ACTIVE, 1, totalRounds);
                case ABANDON -> abandoned();
                default -> throw new InvalidTransitionException(this, event);
            };
            case ROUND_ACTIVE -> switch (event) {
                case ROUND_DEADLINE_REACHED -> new MatchStatus(MatchState.ROUND_EVALUATING, currentRound, totalRounds);
                case ABANDON -> abandoned();
                default -> throw new InvalidTransitionException(this, event);
            };
            case ROUND_EVALUATING -> switch (event) {
                case EVALUATION_COMPLETED, EVALUATION_TIMED_OUT -> currentRound < totalRounds
                        ? new MatchStatus(MatchState.ROUND_ACTIVE, currentRound + 1, totalRounds)
                        : new MatchStatus(MatchState.FINISHED, currentRound, totalRounds);
                case ABANDON -> abandoned();
                default -> throw new InvalidTransitionException(this, event);
            };
            case FINISHED, ABANDONED -> throw new InvalidTransitionException(this, event);
        };
    }

    private MatchStatus abandoned() {
        return new MatchStatus(MatchState.ABANDONED, currentRound, totalRounds);
    }
}
