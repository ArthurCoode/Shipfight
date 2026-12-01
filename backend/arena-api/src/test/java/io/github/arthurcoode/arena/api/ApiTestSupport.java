package io.github.arthurcoode.arena.api;

import io.github.arthurcoode.arena.api.auth.ArenaUser;
import io.github.arthurcoode.arena.api.auth.UserEntity;
import io.github.arthurcoode.arena.api.auth.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Base dos testes da API: contexto Spring completo, PostgreSQL 16 real (Testcontainers),
 * kits reais do repositório e um relógio controlável para testar prazos.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ApiTestSupport.TestClockConfig.class)
// O agendador automático fica desligado: os testes dirigem o tempo com clock.advance() + tick().
// Limites desligados: com o relógio parado as fichas nunca voltariam; há testes próprios que os ligam.
@TestPropertySource(properties = {"arena.scheduler.enabled=false", "arena.rate-limit.enabled=false",
        "management.server.port=0"})
public abstract class ApiTestSupport {

    /** Um único container para todos os testes: o Spring reaproveita o contexto entre as classes. */
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void kits(DynamicPropertyRegistry registry) {
        Path root = Path.of(System.getProperty("arena.repoRoot", "../..")).toAbsolutePath().normalize();
        registry.add("arena.kits-dir", () -> root.resolve("kits").toString());
    }

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected UserRepository users;

    @Autowired
    protected MutableClock clock;

    /** Relógio que o teste avança à mão: "passaram 16 minutos" sem esperar 16 minutos. */
    public static final class MutableClock extends Clock {
        public static final Instant START = Instant.parse("2026-11-29T18:00:00Z");
        private final AtomicReference<Instant> now = new AtomicReference<>(START);

        /** O contexto Spring é compartilhado entre testes: cada teste começa no mesmo instante. */
        public void reset() {
            now.set(START);
        }

        public void advance(Duration duration) {
            now.updateAndGet(instant -> instant.plus(duration));
        }

        @Override
        public Instant instant() {
            return now.get();
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    @TestConfiguration
    static class TestClockConfig {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }

    @BeforeEach
    void resetClock() {
        clock.reset();
    }

    /** Cria um usuário no banco e devolve o principal para {@code with(user(...))}. */
    protected ArenaUser newUser() {
        String email = "jogador-" + UUID.randomUUID() + "@arena.dev";
        UserEntity saved = users.save(new UserEntity(email, "Jogador", "{noop}irrelevante"));
        return new ArenaUser(saved.getId(), saved.getEmail(), saved.getDisplayName(), null);
    }
}
