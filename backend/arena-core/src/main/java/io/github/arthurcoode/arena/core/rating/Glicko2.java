package io.github.arthurcoode.arena.core.rating;

import java.util.List;

/**
 * Glicko-2 (Mark Glickman, "Example of the Glicko-2 system"). Além da nota, guarda a
 * <b>incerteza</b> (deviation): quem jogou pouco muda muito por partida, e quem jogou bastante,
 * pouco. Os passos 2 a 8 do artigo estão indicados no código.
 *
 * <p>Usa {@code double} porque o algoritmo depende de exp/ln. Isso não fere a regra da seção 10:
 * ela vale para o PLACAR, e o rating nunca decide quem venceu. {@link StrictMath} garante o mesmo
 * resultado em qualquer máquina ({@code Math} pode variar no último bit).
 */
public final class Glicko2 {

    /** Quanto a volatilidade pode variar; é o valor do exemplo do artigo (faixa usual: 0,3 a 1,2). */
    private static final double TAU = 0.5;
    private static final double SCALE = 173.7178;
    private static final double EPSILON = 0.000001;

    private Glicko2() {
    }

    public record Rating(double rating, double deviation, double volatility) {

        public static final Rating INITIAL = new Rating(1500, 350, 0.06);

        public Rating {
            if (!Double.isFinite(rating) || !(deviation > 0) || !(volatility > 0)) {
                throw new IllegalArgumentException("rating inválido");
            }
        }
    }

    /** Uma partida do período: o adversário (com a nota de ANTES do período) e 1, 0,5 ou 0. */
    public record Game(Rating opponent, double score) {

        public Game {
            if (score != 0 && score != 0.5 && score != 1) {
                throw new IllegalArgumentException("score precisa ser 0, 0.5 ou 1");
            }
        }
    }

    public static Rating update(Rating player, List<Game> games) {
        // Passo 2: escala interna.
        double mu = (player.rating() - 1500) / SCALE;
        double phi = player.deviation() / SCALE;
        double sigma = player.volatility();
        if (games.isEmpty()) { // quem não jogou no período só fica mais incerto
            return new Rating(player.rating(), SCALE * hypot(phi, sigma), sigma);
        }

        // Passos 3 e 4: variância estimada (v) e melhora estimada (delta).
        double inverseV = 0;
        double sum = 0;
        for (Game game : games) {
            double phiJ = game.opponent().deviation() / SCALE;
            double g = 1 / StrictMath.sqrt(1 + 3 * phiJ * phiJ / (StrictMath.PI * StrictMath.PI));
            double expected = 1 / (1 + StrictMath.exp(-g * (mu - (game.opponent().rating() - 1500) / SCALE)));
            inverseV += g * g * expected * (1 - expected);
            sum += g * (game.score() - expected);
        }
        double v = 1 / inverseV;
        double delta = v * sum;

        // Passos 5 a 7.
        double newSigma = volatility(phi, sigma, v, delta);
        double phiStar = hypot(phi, newSigma);
        double newPhi = 1 / StrictMath.sqrt(1 / (phiStar * phiStar) + 1 / v);
        double newMu = mu + newPhi * newPhi * sum;
        // Passo 8: de volta à escala original.
        return new Rating(SCALE * newMu + 1500, SCALE * newPhi, newSigma);
    }

    /** Passo 5: raiz de f pelo algoritmo Illinois. */
    private static double volatility(double phi, double sigma, double v, double delta) {
        double a = StrictMath.log(sigma * sigma);
        double lower = a;
        double upper;
        if (delta * delta > phi * phi + v) {
            upper = StrictMath.log(delta * delta - phi * phi - v);
        } else {
            int k = 1;
            while (f(a - k * TAU, phi, v, delta, a) < 0) {
                k++;
            }
            upper = a - k * TAU;
        }
        double fLower = f(lower, phi, v, delta, a);
        double fUpper = f(upper, phi, v, delta, a);
        while (StrictMath.abs(upper - lower) > EPSILON) {
            double c = lower + (lower - upper) * fLower / (fUpper - fLower);
            double fC = f(c, phi, v, delta, a);
            if (fC * fUpper <= 0) {
                lower = upper;
                fLower = fUpper;
            } else {
                fLower /= 2;
            }
            upper = c;
            fUpper = fC;
        }
        return StrictMath.exp(lower / 2);
    }

    private static double f(double x, double phi, double v, double delta, double a) {
        double ex = StrictMath.exp(x);
        double d = phi * phi + v + ex;
        return ex * (delta * delta - phi * phi - v - ex) / (2 * d * d) - (x - a) / (TAU * TAU);
    }

    private static double hypot(double a, double b) {
        return StrictMath.sqrt(a * a + b * b);
    }
}
