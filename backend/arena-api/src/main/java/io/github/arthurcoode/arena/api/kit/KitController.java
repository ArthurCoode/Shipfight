package io.github.arthurcoode.arena.api.kit;

import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.submission.DirectoryPackager;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Seção 14.2. O enunciado e os testes públicos ficam na partida (ADR 0015). */
@RestController
@RequestMapping("/api/kits")
public class KitController {

    private final KitCatalog catalog;

    public KitController(KitCatalog catalog) {
        this.catalog = catalog;
    }

    public record RoundView(int number, String title, int durationSeconds) {
    }

    public record KitView(String id, String version, String title, String language, boolean ranked, List<RoundView> rounds) {
        static KitView of(Kit kit) {
            return new KitView(kit.id(), kit.version(), kit.title(), kit.language(), kit.ranked(), kit.rounds().stream()
                    .map(round -> new RoundView(round.number(), round.title(), round.durationSeconds()))
                    .toList());
        }
    }

    @GetMapping
    public List<KitView> list() {
        return catalog.all().stream().map(loaded -> KitView.of(loaded.kit())).toList();
    }

    /** Só o starter/, SEM testes: os públicos de cada rodada só saem quando ela começa (ADR 0015). */
    @GetMapping("/{kitId}/starter.zip")
    public ResponseEntity<byte[]> starter(@PathVariable String kitId) {
        Kit kit = catalog.active(kitId).kit();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(kit.id() + "-starter.zip").build().toString())
                .body(DirectoryPackager.zip(kit.starterDir()));
    }
}
