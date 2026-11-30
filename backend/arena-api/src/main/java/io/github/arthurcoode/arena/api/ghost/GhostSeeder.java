package io.github.arthurcoode.arena.api.ghost;

import io.github.arthurcoode.arena.api.kit.KitCatalog;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

/** Garante um fantasma sintético por faixa para cada kit carregado (seção 12.3, "seed inicial"). */
@Component
public class GhostSeeder implements InitializingBean {

    private final KitCatalog catalog;
    private final GhostService ghosts;

    public GhostSeeder(KitCatalog catalog, GhostService ghosts) {
        this.catalog = catalog;
        this.ghosts = ghosts;
    }

    @Override
    public void afterPropertiesSet() {
        catalog.all().forEach(loaded -> ghosts.seedSynthetic(loaded.kit(), loaded.versionId()));
    }
}
