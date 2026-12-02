package io.github.arthurcoode.arena.api.kit;

import io.github.arthurcoode.arena.api.ArenaProperties;
import io.github.arthurcoode.arena.api.error.ApiException;
import io.github.arthurcoode.arena.api.ghost.GhostService;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.kit.KitLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Os desafios diários que o bot do worker publica em {@code arena.daily-dir} (ADR 0030). A pasta é
 * relida a cada 20 s: um dia novo entra sem reiniciar a API.
 *
 * <p>Kits de dias passados continuam carregados, porque as partidas deles ainda precisam do
 * enunciado e do resultado. Só não aceitam partida nova.
 */
@Component
public class DailyCatalog {

    private static final Logger log = LoggerFactory.getLogger(DailyCatalog.class);

    private final KitCatalog catalog;
    private final GhostService ghosts;
    private final ArenaProperties properties;
    private final Clock clock;

    public DailyCatalog(KitCatalog catalog, GhostService ghosts, ArenaProperties properties, Clock clock) {
        this.catalog = catalog;
        this.ghosts = ghosts;
        this.properties = properties;
        this.clock = clock;
        refresh(); // antes de aceitar requisições, como os kits fixos
    }

    @Scheduled(fixedDelay = 20_000, initialDelay = 20_000)
    public synchronized void refresh() {
        Path root = properties.dailyDir();
        if (root == null || root.toString().isBlank() || !Files.isDirectory(root)) {
            return;
        }
        for (Path day : children(root)) {
            if (!day.getFileName().toString().matches("\\d{4}-\\d{2}-\\d{2}")) {
                continue; // .staging-* ainda está sendo provado
            }
            for (Path dir : children(day)) {
                if (catalog.find(dir.getFileName().toString()).isPresent()) {
                    continue;
                }
                try {
                    Kit kit = KitLoader.load(dir);
                    if (!kit.id().equals(dir.getFileName().toString()) || kit.day() == null || kit.ranked()) {
                        throw new IllegalStateException("id, dia ou ranked inconsistentes");
                    }
                    ghosts.seedSynthetic(kit, catalog.add(kit).versionId());
                } catch (RuntimeException e) { // um kit ruim não derruba os outros
                    log.error("Desafio diário {} ignorado: {}", dir, e.getMessage());
                }
            }
        }
    }

    private static List<Path> children(Path dir) {
        try (Stream<Path> list = Files.list(dir)) {
            return list.filter(Files::isDirectory).sorted().toList();
        } catch (IOException e) {
            log.error("Não foi possível ler {}: {}", dir, e.getMessage());
            return List.of();
        }
    }

    public LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), properties.zone());
    }

    /** O dia em cartaz: o de hoje ou, se o bot falhou, o mais recente que existe. Nunca o de amanhã. */
    public LocalDate currentDay() {
        return catalog.all().stream().map(k -> k.kit().day()).filter(d -> d != null && !d.isAfter(today()))
                .max(LocalDate::compareTo).orElse(null);
    }

    /** Quando o próximo dia entra em cartaz. */
    public Instant renewsAt() {
        return today().plusDays(1).atStartOfDay(properties.zone()).toInstant();
    }

    /** Kits que aceitam partida nova: os permanentes e os do dia em cartaz. */
    public List<KitCatalog.LoadedKit> available() {
        LocalDate day = currentDay();
        List<KitCatalog.LoadedKit> out = new ArrayList<>();
        for (KitCatalog.LoadedKit loaded : catalog.all()) {
            if (loaded.kit().day() == null || loaded.kit().day().equals(day)) {
                out.add(loaded);
            }
        }
        return out;
    }

    public KitCatalog.LoadedKit playable(String kitId) {
        // Um desafio de amanhã responde igual a um que não existe.
        KitCatalog.LoadedKit loaded = visible(kitId);
        if (loaded.kit().day() != null && !loaded.kit().day().equals(currentDay())) {
            throw ApiException.conflict("DAILY_EXPIRED", "este desafio não é mais o de hoje");
        }
        return loaded;
    }

    /** Qualquer kit já lançado (o starter de ontem ainda pode ser baixado por quem está jogando). */
    public KitCatalog.LoadedKit visible(String kitId) {
        KitCatalog.LoadedKit loaded = catalog.active(kitId);
        if (loaded.kit().day() != null && loaded.kit().day().isAfter(today())) {
            throw ApiException.notFound("KIT_NOT_FOUND", "kit não encontrado: " + kitId);
        }
        return loaded;
    }
}
