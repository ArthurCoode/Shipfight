package io.github.arthurcoode.arena.api.kit;

import io.github.arthurcoode.arena.api.error.ApiException;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.kit.Language;
import io.github.arthurcoode.arena.core.submission.DirectoryPackager;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Seção 14.2. O enunciado e os testes públicos ficam na partida (ADR 0015). */
@RestController
@RequestMapping("/api/kits")
public class KitController {

    private final DailyCatalog daily;
    private final Clock clock;

    public KitController(DailyCatalog daily, Clock clock) {
        this.clock = clock;
        this.daily = daily;
    }

    public record RoundView(int number, String title, int durationSeconds) {
    }

    public record LanguageView(String id, String label, String mainFile) {
    }

    /** @param day dia em cartaz, ou null se ainda não há desafio diário */
    public record DailyView(LocalDate day, Instant renewsAt, Instant serverTime) {
    }

    public record KitView(String id, String version, String title, String language, boolean ranked, List<RoundView> rounds,
                          String summary, String tier, LocalDate day, List<LanguageView> languages) {
        static KitView of(Kit kit) {
            return new KitView(kit.id(), kit.version(), kit.title(), kit.language(), kit.ranked(), kit.rounds().stream()
                    .map(round -> new RoundView(round.number(), round.title(), round.durationSeconds()))
                    .toList(), kit.summary(), kit.tier(), kit.day(),
                    kit.languages().stream().map(l -> new LanguageView(l.id(), l.label(), l.mainFile())).toList());
        }
    }

    @GetMapping
    public List<KitView> list() {
        return daily.available().stream().map(loaded -> KitView.of(loaded.kit())).toList();
    }

    @GetMapping("/daily")
    public DailyView daily() {
        return new DailyView(daily.currentDay(), daily.renewsAt(), clock.instant());
    }

    /** Só o starter/, SEM testes: os públicos de cada rodada só saem quando ela começa (ADR 0015). */
    @GetMapping("/{kitId}/starter.zip")
    public ResponseEntity<byte[]> starter(@PathVariable String kitId, @RequestParam(required = false) String language) {
        Kit kit = daily.visible(kitId).kit();
        Language chosen = kit.languages().stream().filter(l -> language == null || l.id().equals(language)).findFirst()
                .orElseThrow(() -> ApiException.notFound("LANGUAGE_NOT_AVAILABLE", "este desafio não aceita essa linguagem"));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(kit.id() + "-" + chosen.id() + "-starter.zip").build().toString())
                .body(DirectoryPackager.zip(kit.starterDir(chosen)));
    }
}
