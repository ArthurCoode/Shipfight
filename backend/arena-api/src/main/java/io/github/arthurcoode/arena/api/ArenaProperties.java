package io.github.arthurcoode.arena.api;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.time.Duration;
import java.time.ZoneId;

/**
 * Configuração da aplicação (prefixo {@code arena} no application.yml).
 *
 * @param kitsDir                pasta com os kits (cada subpasta com kit.yaml)
 * @param maxSubmissionsPerRound anti-abuso da seção 10.3
 * @param roundDurationOverride  SÓ PARA DEMONSTRAÇÃO: substitui a duração de todas as rodadas
 *                               (ex.: 60s para gravar um GIF). Vazio = duração do kit.yaml.
 * @param dailyDir               pasta dos desafios diários publicados pelo bot (ADR 0030); vazio = sem diários
 * @param zone                   fuso em que o dia dos desafios vira
 */
@ConfigurationProperties("arena")
public record ArenaProperties(Path kitsDir, int maxSubmissionsPerRound, Duration roundDurationOverride,
                              Path dailyDir, ZoneId zone) {

    /** Intervalo mínimo entre o prazo de uma rodada e o início da próxima (seção 12.1). */
    public static final Duration ROUND_INTERVAL = Duration.ofSeconds(10);

    /** Prazo máximo de avaliação depois do fim da rodada (ADR 0020). */
    public static final Duration EVALUATION_DEADLINE = Duration.ofSeconds(120);

    /** Validade de uma sala de duelo que não começou (ADR 0029). */
    public static final Duration ROOM_TTL = Duration.ofHours(1);

    public Duration roundDuration(int kitDurationSeconds) {
        return roundDurationOverride != null ? roundDurationOverride : Duration.ofSeconds(kitDurationSeconds);
    }
}
