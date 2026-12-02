package io.github.arthurcoode.arena.api.auth;

import io.github.arthurcoode.arena.api.error.ApiException;
import io.github.arthurcoode.arena.core.kit.TreeHash;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.Map;

/**
 * Convites, redefinição de senha e exclusão de conta (ADR 0031). Convites e links de redefinição
 * são gerados pelo organizador com {@code deploy/admin.sh}: o banco guarda só o hash SHA-256.
 */
@Service
public class AccountService {

    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final Clock clock;

    public AccountService(JdbcTemplate jdbc, PasswordEncoder encoder, Clock clock) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.clock = clock;
    }

    static String hash(String secret) {
        return TreeHash.sha256(secret.strip().getBytes(StandardCharsets.UTF_8));
    }

    /** O limite do BCrypt é em BYTES: "é" ocupa dois. */
    static void checkPassword(String password) {
        int bytes = password.getBytes(StandardCharsets.UTF_8).length;
        if (password.length() < 8 || bytes > 72) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "password: de 8 caracteres a 72 bytes");
        }
    }

    /** Trava o convite antes do cadastro: dois cadastros com o mesmo código não passam juntos. */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void claimInvite(String code, long userId) {
        if (code == null || code.isBlank()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "INVITE_REQUIRED", "o cadastro está aberto só para convidados");
        }
        int used = jdbc.update("""
                UPDATE invites SET used_by = ?, used_at = ?
                WHERE code_hash = ? AND used_by IS NULL AND expires_at > ?
                """, userId, Timestamp.from(clock.instant()), hash(code), Timestamp.from(clock.instant()));
        if (used == 0) {
            throw new ApiException(HttpStatus.FORBIDDEN, "INVALID_INVITE", "convite inválido, expirado ou já usado");
        }
    }

    @Transactional
    public void resetPassword(String token, String password) {
        checkPassword(password);
        List<Long> users = jdbc.queryForList("""
                SELECT user_id FROM password_resets
                WHERE token_hash = ? AND used_at IS NULL AND expires_at > ? FOR UPDATE
                """, Long.class, hash(token == null ? "" : token), Timestamp.from(clock.instant()));
        if (users.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RESET", "link inválido, expirado ou já usado");
        }
        long userId = users.getFirst();
        // Usar um link invalida todos os outros da mesma pessoa.
        jdbc.update("UPDATE password_resets SET used_at = ? WHERE user_id = ? AND used_at IS NULL",
                Timestamp.from(clock.instant()), userId);
        setPassword(userId, password);
    }

    @Transactional
    public void changePassword(long userId, String current, String password) {
        checkPassword(password);
        requirePassword(userId, current);
        setPassword(userId, password);
    }

    /** Troca a senha e derruba TODAS as sessões abertas da conta ({@link SessionVersionFilter}). */
    private void setPassword(long userId, String password) {
        jdbc.update("UPDATE users SET password_hash = ?, session_version = session_version + 1 WHERE id = ? AND deleted_at IS NULL",
                encoder.encode(password), userId);
    }

    private void requirePassword(long userId, String password) {
        String stored = jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, userId);
        if (password == null || !encoder.matches(password, stored)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "WRONG_PASSWORD", "senha atual incorreta");
        }
    }

    /**
     * Exclusão: os dados pessoais somem e o código enviado é apagado. Partidas e notas ficam,
     * anônimas, porque fazem parte do histórico de outras pessoas (o adversário de um duelo).
     */
    @Transactional
    public void delete(long userId, String password) {
        requirePassword(userId, password);
        Integer active = jdbc.queryForObject("""
                SELECT count(*) FROM matches m JOIN match_players p ON p.match_id = m.id
                WHERE p.user_id = ? AND m.state IN ('CREATED', 'ROUND_ACTIVE', 'ROUND_EVALUATING')
                """, Integer.class, userId);
        if (active != null && active > 0) {
            throw ApiException.conflict("HAS_ACTIVE_MATCHES", "encerre ou desista das partidas em aberto antes de excluir a conta");
        }
        jdbc.update("""
                UPDATE users SET email = 'excluido-' || id || '@contas.invalid', display_name = 'Conta excluída',
                  password_hash = ?, session_version = session_version + 1, deleted_at = ?
                WHERE id = ?
                """, encoder.encode(java.util.UUID.randomUUID().toString()), Timestamp.from(clock.instant()), userId);
        jdbc.update("UPDATE submissions SET content = ''::bytea WHERE user_id = ?", userId);
        jdbc.update("UPDATE password_resets SET used_at = ? WHERE user_id = ? AND used_at IS NULL", Timestamp.from(clock.instant()), userId);
    }

    @Transactional
    public long report(long userId, java.util.UUID matchId, String page, String message) {
        if (matchId != null) {
            Integer mine = jdbc.queryForObject("SELECT count(*) FROM match_players WHERE match_id = ? AND user_id = ?",
                    Integer.class, matchId, userId);
            if (mine == null || mine == 0) {
                matchId = null; // não confirma que a partida de outra pessoa existe
            }
        }
        return jdbc.queryForObject("INSERT INTO reports (user_id, match_id, page, message) VALUES (?, ?, ?, ?) RETURNING id",
                Long.class, userId, matchId, page, message.strip());
    }

    public Map<String, Object> config(boolean inviteOnly) {
        return Map.of("inviteOnly", inviteOnly);
    }
}
