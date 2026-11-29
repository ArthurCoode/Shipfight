package io.github.arthurcoode.arena.api;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;

/**
 * Configuração da aplicação (prefixo {@code arena} no application.yml).
 *
 * @param kitsDir                pasta com os kits (cada subpasta com kit.yaml)
 * @param maxSubmissionsPerRound anti-abuso da seção 10.3
 */
@ConfigurationProperties("arena")
public record ArenaProperties(Path kitsDir, int maxSubmissionsPerRound) {
}
