package io.github.arthurcoode.arena.core.kit;

import java.math.BigDecimal;

/**
 * Uma rodada do kit.
 *
 * @param weight peso na pontuação. É {@code BigDecimal} lido do texto do YAML: {@code 1.5}
 *               vira exatamente 1.5, sem passar por double.
 */
public record KitRound(int number, String title, int durationSeconds, BigDecimal weight) {
}
