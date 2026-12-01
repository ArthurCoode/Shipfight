package io.github.arthurcoode.arena.core.rating;

import io.github.arthurcoode.arena.core.rating.Glicko2.Game;
import io.github.arthurcoode.arena.core.rating.Glicko2.Rating;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class Glicko2Test {

    /** O exemplo do artigo original: 1500/200/0,06 contra três adversários, tau = 0,5. */
    @Test
    void exemploDoArtigoDeGlickman() {
        Rating updated = Glicko2.update(new Rating(1500, 200, 0.06), List.of(
                new Game(new Rating(1400, 30, 0.06), 1),
                new Game(new Rating(1550, 100, 0.06), 0),
                new Game(new Rating(1700, 300, 0.06), 0)));

        assertThat(updated.rating()).isCloseTo(1464.06, within(0.01));
        assertThat(updated.deviation()).isCloseTo(151.52, within(0.01));
        assertThat(updated.volatility()).isCloseTo(0.05999, within(0.00001));
    }

    @Test
    void vitoriaEDerrotaEntreIguaisSaoSimetricas() {
        Rating winner = Glicko2.update(Rating.INITIAL, List.of(new Game(Rating.INITIAL, 1)));
        Rating loser = Glicko2.update(Rating.INITIAL, List.of(new Game(Rating.INITIAL, 0)));

        assertThat(winner.rating()).isGreaterThan(1500);
        assertThat(winner.rating() - 1500).isCloseTo(1500 - loser.rating(), within(1e-6));
        assertThat(winner.deviation()).as("jogar diminui a incerteza").isLessThan(350);
    }

    @Test
    void empateEntreIguaisNaoMudaANota() {
        assertThat(Glicko2.update(Rating.INITIAL, List.of(new Game(Rating.INITIAL, 0.5))).rating())
                .isCloseTo(1500, within(1e-9));
    }

    /** Resultado muito improvável: cobre o ramo delta² > phi² + v do passo 5. */
    @Test
    void zebraAumentaAVolatilidade() {
        Rating underdog = new Rating(1200, 50, 0.06);
        Rating updated = Glicko2.update(underdog, List.of(new Game(new Rating(2400, 50, 0.06), 1)));
        assertThat(updated.volatility()).isGreaterThan(0.06);
        assertThat(updated.rating()).isGreaterThan(1200);
    }

    @Test
    void semPartidasSoAIncertezaAumenta() {
        Rating updated = Glicko2.update(new Rating(1500, 200, 0.06), List.of());
        assertThat(updated.rating()).isEqualTo(1500);
        assertThat(updated.deviation()).isCloseTo(200.27, within(0.01));
    }

    @Test
    void mesmaEntradaMesmoResultado() {
        List<Game> games = List.of(new Game(new Rating(1623.45, 87.6, 0.0597), 1));
        Rating first = Glicko2.update(new Rating(1511.1, 222.2, 0.06), games);
        for (int i = 0; i < 5; i++) {
            assertThat(Glicko2.update(new Rating(1511.1, 222.2, 0.06), games)).isEqualTo(first);
        }
    }

    @Test
    void recusaEntradaInvalida() {
        assertThatThrownBy(() -> new Game(Rating.INITIAL, 0.7)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Rating(Double.NaN, 350, 0.06)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Rating(1500, 0, 0.06)).isInstanceOf(IllegalArgumentException.class);
    }
}
