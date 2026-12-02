package io.github.arthurcoode.arena.api.match;

import io.github.arthurcoode.arena.api.auth.ArenaUser;
import io.github.arthurcoode.arena.api.error.ApiException;
import io.github.arthurcoode.arena.api.events.MatchChanged;
import io.github.arthurcoode.arena.api.kit.KitCatalog;
import io.github.arthurcoode.arena.api.rating.RatingService;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.match.MatchState;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * O que só existe no duelo (Etapa 6, ADR 0028): convite, entrada, "pronto" e abandono.
 *
 * <p><b>Ordem dos locks:</b> partida, depois jogadores por id. A linha da partida é travada com
 * {@code FOR NO KEY UPDATE}: um {@code FOR UPDATE} comum conflitaria com a checagem de chave
 * estrangeira do INSERT de uma submissão, que já segura a linha do jogador, e daria deadlock.
 */
@Service
public class DuelService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final MatchRepository matches;
    private final KitCatalog catalog;
    private final RatingService ratings;
    private final ApplicationEventPublisher events;

    public DuelService(JdbcTemplate jdbc, MatchRepository matches, KitCatalog catalog, RatingService ratings,
                       ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.matches = matches;
        this.catalog = catalog;
        this.ratings = ratings;
        this.events = events;
    }

    public record Invite(UUID matchId, String kitId, String kitTitle, Tier tier, boolean ranked, String hostName,
                         boolean joined, String language, String languageLabel) {
    }

    /** 128 bits aleatórios: o link É a autorização para entrar, então não pode ser adivinhado. */
    static String newInviteCode() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** O que o convidado vê antes de aceitar. Só enquanto a sala está aberta e tem vaga. */
    @Transactional(readOnly = true)
    public Invite invite(ArenaUser user, String code) {
        MatchEntity match = matches.findById(matchIdOf(code)).orElseThrow(DuelService::inviteNotFound);
        return openInvite(user, match);
    }

    @Transactional
    public UUID join(ArenaUser user, String code) {
        UUID matchId = matchIdOf(code);
        lockMatch(matchId); // dois convidados ao mesmo tempo: o segundo espera e encontra a sala cheia
        Invite invite = openInvite(user, matches.findById(matchId).orElseThrow(DuelService::inviteNotFound));
        if (!invite.joined()) {
            jdbc.update("INSERT INTO match_players (match_id, user_id) VALUES (?, ?)", matchId, user.id());
            events.publishEvent(MatchChanged.state(matchId));
        }
        return matchId;
    }

    private Invite openInvite(ArenaUser user, MatchEntity match) {
        List<Long> players = playerIds(match.getId());
        boolean joined = players.contains(user.id());
        if (!joined && match.getState() != MatchState.CREATED) {
            throw inviteNotFound();
        }
        if (!joined && players.size() >= 2) {
            throw ApiException.conflict("DUEL_FULL", "este duelo já tem dois jogadores");
        }
        Kit kit = catalog.byVersionId(match.getKitVersionId()).kit();
        String host = jdbc.queryForObject("SELECT display_name FROM users WHERE id = ?", String.class, match.getHostId());
        return new Invite(match.getId(), kit.id(), kit.title(), match.getTier(), match.isRanked(), host, joined,
                match.getLanguage().id(), match.getLanguage().label());
    }

    /** Marca o jogador como pronto; devolve true quando os dois estão. Exige a partida travada. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean markReady(UUID matchId, long userId, Instant now) {
        if (playerIds(matchId).size() < 2) {
            throw ApiException.conflict("DUEL_WAITING_OPPONENT", "o adversário ainda não entrou");
        }
        jdbc.update("UPDATE match_players SET ready_at = COALESCE(ready_at, ?) WHERE match_id = ? AND user_id = ?",
                Timestamp.from(now), matchId, userId);
        Integer waiting = jdbc.queryForObject(
                "SELECT count(*) FROM match_players WHERE match_id = ? AND ready_at IS NULL", Integer.class, matchId);
        return waiting != null && waiting == 0;
    }

    /**
     * Seção 12.2: quem fica vence por W.O. só se tiver ao menos 1 submissão válida; senão a partida
     * é anulada e não conta no rating.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void forfeit(MatchEntity match, Kit kit, long quitter, Instant now) {
        long opponent = playerIds(match.getId()).stream().filter(id -> id != quitter).findFirst().orElseThrow();
        Integer valid = jdbc.queryForObject(
                "SELECT count(*) FROM submissions WHERE match_id = ? AND user_id = ? AND status = 'ACCEPTED'",
                Integer.class, match.getId(), opponent);
        if (valid == null || valid == 0) {
            return;
        }
        jdbc.update("UPDATE match_players SET result = 'WIN' WHERE match_id = ? AND user_id = ?", match.getId(), opponent);
        rate(match, kit, opponent, quitter, 1, now);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void rate(MatchEntity match, Kit kit, long first, long second, double firstScore, Instant now) {
        if (match.isRanked()) {
            ratings.apply(match.getId(), match.getLanguage().id(), match.getTier().name(), first, second, firstScore, now);
        }
    }

    public void lockMatch(UUID matchId) {
        jdbc.queryForList("SELECT 1 FROM matches WHERE id = ? FOR NO KEY UPDATE", matchId);
    }

    /** Espera as submissões em andamento: depois disto, ou elas já contam, ou verão a partida encerrada. */
    public void lockPlayers(UUID matchId) {
        jdbc.queryForList("SELECT user_id FROM match_players WHERE match_id = ? ORDER BY user_id FOR UPDATE", matchId);
    }

    public List<Long> playerIds(UUID matchId) {
        return jdbc.queryForList("SELECT user_id FROM match_players WHERE match_id = ? ORDER BY user_id", Long.class, matchId);
    }

    private UUID matchIdOf(String code) {
        return jdbc.queryForList("SELECT id FROM matches WHERE invite_code = ?", UUID.class, code).stream()
                .findFirst().orElseThrow(DuelService::inviteNotFound);
    }

    private static ApiException inviteNotFound() {
        return ApiException.notFound("INVITE_NOT_FOUND", "convite inválido ou encerrado");
    }
}
