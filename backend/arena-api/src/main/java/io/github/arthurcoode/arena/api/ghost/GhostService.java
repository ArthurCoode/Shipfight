package io.github.arthurcoode.arena.api.ghost;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.arthurcoode.arena.api.match.MatchScoring;
import io.github.arthurcoode.arena.api.match.Tier;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.kit.KitRound;
import io.github.arthurcoode.arena.core.scoring.RoundScore;
import io.github.arthurcoode.arena.core.scoring.TieBreaker;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Fantasmas (seção 12.3): a linha do tempo gravada de uma partida, reproduzida como adversário.
 *
 * <ul>
 *   <li><b>Reais</b>: gravados de toda partida FINISHED com pontuação acima de zero.</li>
 *   <li><b>Sintéticos</b> (seed): um por faixa, a partir da solução {@code reference/} (passa em
 *       tudo) com tempos simulados, mais lentos na faixa júnior. Marcados {@code is_synthetic}.</li>
 * </ul>
 * Na escolha, fantasmas reais têm preferência sobre os sintéticos.
 *
 * <p>Partidas contra fantasma não alteram rating (Etapa 6).
 */
@Service
public class GhostService {

    /** Fração da duração da rodada em que o fantasma sintético "submete", por faixa. */
    private static final Map<Tier, Double> SYNTHETIC_PACE = Map.of(Tier.JUNIOR, 0.9, Tier.PLENO, 0.75, Tier.SENIOR, 0.6);

    private final JdbcTemplate jdbc;
    private final MatchScoring scoring;
    private final ObjectMapper json = new ObjectMapper();

    public GhostService(JdbcTemplate jdbc, MatchScoring scoring) {
        this.jdbc = jdbc;
        this.scoring = scoring;
    }

    /** Um evento da linha do tempo: uma avaliação concluída. Formato de {@code events_json}. */
    public record GhostEvent(int round, long at_seconds, int passed, int total, BigDecimal score) {
    }

    public record Ghost(long id, String displayName, boolean synthetic, BigDecimal finalScore, List<GhostEvent> events) {
    }

    // ---------- seed ----------

    public void seedSynthetic(Kit kit, long kitVersionId) {
        for (Tier tier : Tier.values()) {
            if (kit.tier() != null && !kit.tier().equals(tier.name())) {
                continue; // desafio de uma faixa só
            }
            Integer existing = jdbc.queryForObject(
                    "SELECT count(*) FROM ghost_runs WHERE kit_version_id = ? AND tier = ? AND is_synthetic",
                    Integer.class, kitVersionId, tier.name());
            if (existing != null && existing > 0) {
                continue;
            }
            List<GhostEvent> events = new ArrayList<>();
            for (KitRound round : kit.rounds()) {
                int total = scoring.hiddenTotal(kit, round.number());
                long at = Math.round(round.durationSeconds() * SYNTHETIC_PACE.get(tier));
                events.add(new GhostEvent(round.number(), at, total, total,
                        new RoundScore(round.number(), round.weight(), total, total).displayPoints()));
            }
            jdbc.update("""
                    INSERT INTO ghost_runs (kit_version_id, tier, display_name, final_score, is_synthetic, events_json)
                    VALUES (?, ?, ?, ?, true, ?::jsonb)
                    """, kitVersionId, tier.name(), "Fantasma de referência", kit.maxScore(), write(events));
        }
    }

    // ---------- escolha e leitura ----------

    /** Um fantasma da mesma versão do kit e da mesma faixa; reais primeiro (seção 12.3). */
    public Optional<Long> choose(long kitVersionId, Tier tier) {
        List<Long> ids = jdbc.queryForList("""
                SELECT id FROM ghost_runs WHERE kit_version_id = ? AND tier = ?
                ORDER BY is_synthetic, random() LIMIT 1
                """, Long.class, kitVersionId, tier.name());
        return ids.stream().findFirst();
    }

    public Ghost load(long ghostRunId) {
        return jdbc.queryForObject("SELECT id, display_name, is_synthetic, final_score, events_json FROM ghost_runs WHERE id = ?",
                (rs, n) -> new Ghost(rs.getLong("id"), rs.getString("display_name"), rs.getBoolean("is_synthetic"),
                        rs.getBigDecimal("final_score"), read(rs.getString("events_json"))), ghostRunId);
    }

    /** O fantasma como adversário no desempate: última avaliação de cada rodada. */
    public TieBreaker.PlayerResult asPlayer(Ghost ghost, Kit kit) {
        Map<Integer, GhostEvent> lastPerRound = new HashMap<>();
        ghost.events().stream()
                .sorted(Comparator.comparingLong(GhostEvent::at_seconds))
                .forEach(event -> lastPerRound.put(event.round(), event));
        Map<Integer, Long> seconds = new HashMap<>();
        lastPerRound.forEach((round, event) -> seconds.put(round, event.at_seconds()));
        KitRound lastRound = kit.rounds().getLast();
        GhostEvent last = lastPerRound.get(lastRound.number());
        RoundScore lastScore = last == null ? null
                : new RoundScore(lastRound.number(), lastRound.weight(), last.passed(), last.total());
        return new TieBreaker.PlayerResult(ghost.finalScore(), lastScore,
                TieBreaker.submissionSeconds(kit.rounds(), seconds));
    }

    // ---------- gravação a partir de uma partida ----------

    /**
     * Grava o fantasma de uma partida terminada: cada avaliação que contou para o placar vira um
     * evento. Partidas com 0 pontos não viram fantasma (seriam adversários sem graça).
     * O nome é neutro ("Fantasma #N"): o fantasma não expõe quem jogou.
     */
    public void recordFromMatch(UUID matchId, long userId, long kitVersionId, Tier tier, BigDecimal finalScore,
                                Map<Integer, java.time.Instant> starts, Map<Integer, java.time.Instant> closes) {
        if (finalScore.signum() == 0) {
            return;
        }
        List<GhostEvent> events = new ArrayList<>();
        jdbc.query("""
                SELECT s.round_number, s.received_at, j.finished_at, r.passed, r.total, r.score
                FROM submissions s
                JOIN evaluation_jobs j ON j.submission_id = s.id
                JOIN evaluation_results r ON r.job_id = j.id
                WHERE s.match_id = ? AND s.user_id = ? AND s.status = 'ACCEPTED' AND j.status = 'DONE'
                ORDER BY s.received_at, s.id
                """, rs -> {
            int round = rs.getInt("round_number");
            java.time.Instant close = closes.get(round);
            java.time.Instant finished = rs.getTimestamp("finished_at").toInstant();
            if (starts.containsKey(round) && (close == null || !finished.isAfter(close))) {
                long at = Math.max(0, java.time.Duration.between(starts.get(round),
                        rs.getTimestamp("received_at").toInstant()).toSeconds());
                events.add(new GhostEvent(round, at, rs.getInt("passed"), rs.getInt("total"), rs.getBigDecimal("score")));
            }
        }, matchId, userId);

        Long id = jdbc.queryForObject("""
                INSERT INTO ghost_runs (kit_version_id, source_match_id, tier, display_name, final_score, is_synthetic, events_json)
                VALUES (?, ?, ?, 'Fantasma', ?, false, ?::jsonb) RETURNING id
                """, Long.class, kitVersionId, matchId, tier.name(), finalScore, write(events));
        jdbc.update("UPDATE ghost_runs SET display_name = ? WHERE id = ?", "Fantasma #" + id, id);
    }

    private String write(List<GhostEvent> events) {
        try {
            return json.writeValueAsString(events);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private List<GhostEvent> read(String events) {
        try {
            return json.readValue(events, new TypeReference<>() { });
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("events_json inválido", e);
        }
    }
}
