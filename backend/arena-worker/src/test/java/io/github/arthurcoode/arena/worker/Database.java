package io.github.arthurcoode.arena.worker;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;

import java.time.Duration;
import java.util.UUID;

/**
 * Um PostgreSQL 16 real (Testcontainers), compartilhado por todos os testes do worker, com o MESMO
 * schema da API (migrações do arena-schema aplicadas pelo Flyway).
 */
final class Database {

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
    static final HikariDataSource DATA_SOURCE;
    static final JdbcTemplate JDBC;
    static final TransactionTemplate TRANSACTIONS;

    static {
        POSTGRES.start();
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(POSTGRES.getJdbcUrl());
        config.setUsername(POSTGRES.getUsername());
        config.setPassword(POSTGRES.getPassword());
        config.setMaximumPoolSize(10);
        DATA_SOURCE = new HikariDataSource(config);
        Flyway.configure().dataSource(DATA_SOURCE).locations("classpath:db/migration").load().migrate();
        JDBC = new JdbcTemplate(DATA_SOURCE);
        TRANSACTIONS = new TransactionTemplate(new DataSourceTransactionManager(DATA_SOURCE));
    }

    private Database() {
    }

    static void clean() {
        JDBC.execute("TRUNCATE test_case_results, evaluation_results, evaluation_jobs, submissions, match_rounds, "
                + "match_players, matches, kit_versions, kits, users RESTART IDENTITY CASCADE");
    }

    static WorkerProperties properties(int concurrency, Duration staleAfter, Duration recoveryInterval) {
        return new WorkerProperties("test", concurrency, Duration.ofMillis(50), staleAfter, recoveryInterval, 3, null, null, null, null);
    }

    /** Partida mínima com uma versão de kit; devolve o id da partida. */
    static UUID match(String hiddenTestsHash) {
        JDBC.update("INSERT INTO users (email, display_name, password_hash) VALUES ('j@a.dev', 'J', 'x') ON CONFLICT DO NOTHING");
        JDBC.update("INSERT INTO kits (id, title) VALUES ('api-tarefas', 'API de Tarefas') ON CONFLICT DO NOTHING");
        Long kitVersion = JDBC.queryForObject("""
                INSERT INTO kit_versions (kit_id, version, hidden_tests_hash, runtime_image, config_json)
                VALUES ('api-tarefas', '1.0.0', ?, 'arena-sandbox-python:3.12', '{}')
                ON CONFLICT (kit_id, version) DO UPDATE SET hidden_tests_hash = EXCLUDED.hidden_tests_hash
                RETURNING id
                """, Long.class, hiddenTestsHash);
        UUID match = UUID.randomUUID();
        JDBC.update("INSERT INTO matches (id, kit_version_id, mode, tier, state, current_round) "
                + "VALUES (?, ?, 'SOLO_GHOST', 'JUNIOR', 'ROUND_ACTIVE', 1)", match, kitVersion);
        return match;
    }

    /** Submissão ACCEPTED com um job PENDING; devolve o id do job. */
    static long job(UUID match, int round, byte[] content) {
        Long user = JDBC.queryForObject("SELECT id FROM users LIMIT 1", Long.class);
        Long submission = JDBC.queryForObject("""
                INSERT INTO submissions (match_id, user_id, round_number, status, sha256, size_bytes, content)
                VALUES (?, ?, ?, 'ACCEPTED', ?, ?, ?) RETURNING id
                """, Long.class, match, user, round, "0".repeat(64), content.length, content);
        return JDBC.queryForObject("INSERT INTO evaluation_jobs (submission_id) VALUES (?) RETURNING id",
                Long.class, submission);
    }

    static String status(long job) {
        return JDBC.queryForObject("SELECT status FROM evaluation_jobs WHERE id = ?", String.class, job);
    }

    static int attempts(long job) {
        return JDBC.queryForObject("SELECT attempts FROM evaluation_jobs WHERE id = ?", Integer.class, job);
    }
}
