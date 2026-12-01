package io.github.arthurcoode.arena.api.rating;

import io.github.arthurcoode.arena.core.rating.Glicko2;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Rating por (linguagem, faixa), só de duelos de kits competitivos (ADR 0027 e 0028). A conta é
 * do {@link Glicko2}; aqui ficam o lock e a gravação. Cada duelo é um período de uma partida.
 */
@Service
public class RatingService {

    private final JdbcTemplate jdbc;

    public RatingService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record RatingView(String language, String tier, BigDecimal rating, BigDecimal deviation, int games) {
    }

    public record RatingChange(BigDecimal before, BigDecimal after) {
    }

    /**
     * Precisa rodar na MESMA transação que encerra a partida: ou os dois acontecem, ou nenhum.
     *
     * @param firstScore resultado do primeiro jogador: 1 vitória, 0,5 empate, 0 derrota
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void apply(UUID matchId, String language, String tier, long first, long second, double firstScore, Instant now) {
        // Sempre na ordem do id: dois duelos que terminam juntos com os mesmos jogadores não se travam.
        long low = Math.min(first, second);
        long high = Math.max(first, second);
        Glicko2.Rating lowRating = lock(low, language, tier, now);
        Glicko2.Rating highRating = lock(high, language, tier, now);
        double lowScore = low == first ? firstScore : 1 - firstScore;
        // Os dois usam a nota de ANTES do adversário.
        save(matchId, low, language, tier, lowRating,
                Glicko2.update(lowRating, List.of(new Glicko2.Game(highRating, lowScore))), now);
        save(matchId, high, language, tier, highRating,
                Glicko2.update(highRating, List.of(new Glicko2.Game(lowRating, 1 - lowScore))), now);
    }

    private Glicko2.Rating lock(long userId, String language, String tier, Instant now) {
        Glicko2.Rating initial = Glicko2.Rating.INITIAL;
        jdbc.update("""
                INSERT INTO ratings (user_id, language, tier, rating, deviation, volatility, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING
                """, userId, language, tier, scaled(initial.rating(), 2), scaled(initial.deviation(), 2),
                scaled(initial.volatility(), 6), Timestamp.from(now));
        return jdbc.queryForObject("""
                SELECT rating, deviation, volatility FROM ratings
                WHERE user_id = ? AND language = ? AND tier = ? FOR UPDATE
                """, (rs, n) -> new Glicko2.Rating(rs.getDouble(1), rs.getDouble(2), rs.getDouble(3)),
                userId, language, tier);
    }

    private void save(UUID matchId, long userId, String language, String tier, Glicko2.Rating before,
                      Glicko2.Rating after, Instant now) {
        BigDecimal rating = scaled(after.rating(), 2);
        BigDecimal deviation = scaled(after.deviation(), 2);
        BigDecimal volatility = scaled(after.volatility(), 6);
        jdbc.update("""
                INSERT INTO rating_changes (match_id, user_id, rating_before, rating_after, deviation_before,
                  deviation_after, volatility_before, volatility_after, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, matchId, userId, scaled(before.rating(), 2), rating, scaled(before.deviation(), 2), deviation,
                scaled(before.volatility(), 6), volatility, Timestamp.from(now));
        jdbc.update("""
                UPDATE ratings SET rating = ?, deviation = ?, volatility = ?, games = games + 1, updated_at = ?
                WHERE user_id = ? AND language = ? AND tier = ?
                """, rating, deviation, volatility, Timestamp.from(now), userId, language, tier);
    }

    public List<RatingView> of(long userId) {
        return jdbc.query("""
                SELECT language, tier, rating, deviation, games FROM ratings
                WHERE user_id = ? AND games > 0 ORDER BY language, tier
                """, (rs, n) -> new RatingView(rs.getString(1), rs.getString(2), rs.getBigDecimal(3),
                rs.getBigDecimal(4), rs.getInt(5)), userId);
    }

    public Optional<RatingChange> change(UUID matchId, long userId) {
        return jdbc.query("SELECT rating_before, rating_after FROM rating_changes WHERE match_id = ? AND user_id = ?",
                (rs, n) -> new RatingChange(rs.getBigDecimal(1), rs.getBigDecimal(2)), matchId, userId).stream().findFirst();
    }

    private static BigDecimal scaled(double value, int scale) {
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP);
    }
}
