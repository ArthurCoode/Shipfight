package io.github.arthurcoode.arena.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.arthurcoode.arena.api.auth.ArenaUser;
import io.github.arthurcoode.arena.api.match.RoundScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import java.io.ByteArrayOutputStream;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Fases A e B do beta (ADR 0031): prática, concluir rodada, senha, conta e relatos. */
class BetaTest extends ApiTestSupport {

    @Autowired
    RoundScheduler scheduler;

    private final ObjectMapper json = new ObjectMapper();
    private ArenaUser player;

    @BeforeEach
    void setUp() {
        player = newUser();
    }

    private UUID started(ArenaUser who, String mode) throws Exception {
        UUID id = UUID.fromString(json.readTree(mvc.perform(post("/api/matches").with(user(who)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"kitId\":\"api-tarefas\",\"tier\":\"JUNIOR\",\"mode\":\"" + mode + "\"}"))
                .andReturn().getResponse().getContentAsString()).get("matchId").asText());
        if (mode.equals("SOLO_GHOST")) {
            mvc.perform(post("/api/matches/{id}/start", id).with(user(who)).with(csrf())).andExpect(status().isOk());
        }
        return id;
    }

    private static byte[] zip() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            out.putNextEntry(new ZipEntry("main.py"));
            out.closeEntry();
        }
        return bytes.toByteArray();
    }

    private ResultActions send(ArenaUser who, UUID match, String kind) throws Exception {
        return mvc.perform(multipart("/api/matches/{id}/rounds/1/" + kind, match)
                .file(new MockMultipartFile("file", "s.zip", "application/zip", zip())).with(user(who)).with(csrf()));
    }

    private JsonNode read(ArenaUser who, String path) throws Exception {
        return json.readTree(mvc.perform(get(path).with(user(who))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    // ---------- testar antes de enviar ----------

    @Test
    void praticaNaoPontuaNaoGastaTentativaENaoCancelaOEnvio() throws Exception {
        UUID match = started(player, "SOLO_GHOST");
        send(player, match, "submissions").andExpect(status().isAccepted());
        send(player, match, "practice").andExpect(status().isAccepted());

        assertThat(jdbc.queryForList("""
                SELECT s.status || ':' || j.status || ':' || j.priority FROM submissions s JOIN evaluation_jobs j ON j.submission_id = s.id
                WHERE s.match_id = ? ORDER BY s.id""", String.class, match))
                .as("o envio que vale ponto continua na fila, e na frente").containsExactly("ACCEPTED:PENDING:0", "PRACTICE:PENDING:1");
        assertThat(read(player, "/api/matches/" + match + "/rounds/1/submissions")).as("prática não aparece entre os envios").hasSize(1);
        assertThat(read(player, "/api/matches/" + match + "/rounds/1/practice")).hasSize(1);
        for (int i = 0; i < 10; i++) {
            send(player, match, "practice").andExpect(status().isAccepted());
        }
        send(player, match, "submissions").andExpect(status().isAccepted()); // as 10 tentativas continuam livres
    }

    @Test
    void praticaMostraODiagnosticoEOStderrENaoEntraNoPlacar() throws Exception {
        UUID match = started(player, "SOLO_GHOST");
        long id = json.readTree(send(player, match, "practice").andReturn().getResponse().getContentAsString()).get("submissionId").asLong();
        Long job = jdbc.queryForObject("SELECT id FROM evaluation_jobs WHERE submission_id = ?", Long.class, id);
        jdbc.update("UPDATE evaluation_jobs SET status = 'DONE', finished_at = ? WHERE id = ?", Timestamp.from(Instant.now()), job);
        Long result = jdbc.queryForObject("""
                INSERT INTO evaluation_results (job_id, passed, total, score, duration_ms, kit_version, hidden_tests_hash,
                  runtime_image, harness_version, submission_sha256, stderr_excerpt)
                VALUES (?, 0, 1, 100.00, 1, '1.0.0', ?, 'img', '0.1.0', ?, 'Traceback: NameError') RETURNING id
                """, Long.class, job, "a".repeat(64), "0".repeat(64));
        jdbc.update("INSERT INTO test_case_results (result_id, position, case_name, case_round, status, duration_ms, detail) "
                + "VALUES (?, 0, 'pub_r1_x', 1, 'CRASHED', 1, 'esperado: {\"ok\": false}')", result);

        JsonNode practice = read(player, "/api/matches/" + match + "/rounds/1/practice").get(0);
        assertThat(practice.get("cases").get(0).get("detail").asText()).contains("esperado");
        assertThat(practice.get("stderr").asText()).contains("NameError");
        assertThat(practice.get("feedback").toString()).contains("Trecho do log");
        assertThat(read(player, "/api/matches/" + match).get("myScore").decimalValue()).isEqualByComparingTo("0");
    }

    @Test
    void praticaDepoisDoPrazoNaoEGravada() throws Exception {
        UUID match = started(player, "SOLO_GHOST");
        clock.advance(Duration.ofSeconds(901));
        send(player, match, "practice").andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM submissions WHERE match_id = ?", Integer.class, match)).isZero();
    }

    // ---------- concluir rodada ----------

    @Test
    void concluirSozinhoFechaARodadaNaHora() throws Exception {
        UUID match = started(player, "SOLO_GHOST");
        clock.advance(Duration.ofSeconds(120));
        mvc.perform(post("/api/matches/{id}/rounds/1/finish", match).with(user(player)).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.finishedRound").value(true));
        send(player, match, "submissions").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ROUND_FINISHED"));
        scheduler.tick();
        assertThat(read(player, "/api/matches/" + match).get("state").asText()).isEqualTo("ROUND_EVALUATING");
        mvc.perform(post("/api/matches/{id}/rounds/2/finish", match).with(user(player)).with(csrf())).andExpect(status().isConflict());
    }

    @Test
    void noDueloSoFechaQuandoOsDoisConcluem() throws Exception {
        ArenaUser guest = newUser();
        UUID match = started(player, "DUEL");
        String code = jdbc.queryForObject("SELECT invite_code FROM matches WHERE id = ?", String.class, match);
        mvc.perform(post("/api/duels/" + code + "/join").with(user(guest)).with(csrf()));
        mvc.perform(post("/api/matches/{id}/start", match).with(user(player)).with(csrf()));
        mvc.perform(post("/api/matches/{id}/start", match).with(user(guest)).with(csrf()));

        mvc.perform(post("/api/matches/{id}/rounds/1/finish", match).with(user(player)).with(csrf())).andExpect(status().isOk());
        assertThat(read(guest, "/api/matches/" + match).get("opponent").get("finishedRound").asBoolean()).isTrue();
        scheduler.tick();
        assertThat(read(player, "/api/matches/" + match).get("state").asText()).as("o outro ainda joga").isEqualTo("ROUND_ACTIVE");
        send(guest, match, "submissions").andExpect(status().isAccepted());
        mvc.perform(post("/api/matches/{id}/rounds/1/finish", match).with(user(guest)).with(csrf())).andExpect(status().isOk());
        scheduler.tick();
        assertThat(read(player, "/api/matches/" + match).get("state").asText()).isEqualTo("ROUND_EVALUATING");
    }

    // ---------- senha, sessões e conta ----------

    private String email() {
        return jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, player.id());
    }

    private MockHttpSession login(String password) throws Exception {
        return (MockHttpSession) mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email() + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
    }

    private void password(String value) {
        jdbc.update("UPDATE users SET password_hash = ? WHERE id = ?",
                new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(value), player.id());
    }

    @Test
    void linkDeRedefinicaoFuncionaUmaVezEDerrubaAsSessoes() throws Exception {
        password("senha-antiga-1");
        MockHttpSession old = login("senha-antiga-1");
        jdbc.update("INSERT INTO password_resets (token_hash, user_id, expires_at) VALUES (?, ?, ?)",
                io.github.arthurcoode.arena.core.kit.TreeHash.sha256("token-secreto".getBytes()), player.id(),
                Timestamp.from(clock.instant().plus(Duration.ofHours(1))));
        String body = "{\"token\":\"token-secreto\",\"password\":\"senha-nova-123\"}";
        mvc.perform(post("/api/auth/password-reset").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/auth/password-reset").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_RESET"));
        mvc.perform(get("/api/me").session(old)).andExpect(status().isUnauthorized());
        login("senha-nova-123");
    }

    @Test
    void linkVencidoNaoServe() throws Exception {
        jdbc.update("INSERT INTO password_resets (token_hash, user_id, expires_at) VALUES (?, ?, ?)",
                io.github.arthurcoode.arena.core.kit.TreeHash.sha256("vencido".getBytes()), player.id(),
                Timestamp.from(clock.instant().minusSeconds(1)));
        mvc.perform(post("/api/auth/password-reset").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"vencido\",\"password\":\"senha-nova-123\"}")).andExpect(status().isBadRequest());
    }

    @Test
    void trocarASenhaMantemEstaSessaoEDerrubaAsOutras() throws Exception {
        password("senha-antiga-1");
        MockHttpSession here = login("senha-antiga-1");
        MockHttpSession other = login("senha-antiga-1");
        mvc.perform(post("/api/me/password").session(here).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"current\":\"errada-123\",\"password\":\"senha-nova-123\"}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/me/password").session(here).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"current\":\"senha-antiga-1\",\"password\":\"senha-nova-123\"}")).andExpect(status().isNoContent());
        mvc.perform(get("/api/me").session(here)).andExpect(status().isOk());
        mvc.perform(get("/api/me").session(other)).andExpect(status().isUnauthorized());
    }

    @Test
    void excluirAContaAnonimizaApagaOCodigoEImpedeLogin() throws Exception {
        password("senha-antiga-1");
        String email = email();
        UUID match = started(player, "SOLO_GHOST");
        send(player, match, "submissions");
        MockHttpSession session = login("senha-antiga-1");
        mvc.perform(delete("/api/me").session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"senha-antiga-1\"}")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HAS_ACTIVE_MATCHES"));
        mvc.perform(post("/api/matches/{id}/abandon", match).session(session).with(csrf()));
        mvc.perform(delete("/api/me").session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"senha-antiga-1\"}")).andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT display_name FROM users WHERE id = ?", String.class, player.id())).isEqualTo("Conta excluída");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE email = ?", Integer.class, email)).isZero();
        assertThat(jdbc.queryForObject("SELECT max(length(content)) FROM submissions WHERE user_id = ?", Integer.class, player.id())).isZero();
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"senha-antiga-1\"}")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").with(user(player))).andExpect(status().isUnauthorized());
    }

    @Test
    void relatoGuardaAPaginaENaoVazaPartidaAlheia() throws Exception {
        UUID other = started(newUser(), "SOLO_GHOST");
        UUID mine = started(player, "SOLO_GHOST");
        for (UUID match : new UUID[] {mine, other}) {
            mvc.perform(post("/api/reports").with(user(player)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"message\":\"  o enunciado está confuso  \",\"page\":\"/partidas/x\",\"matchId\":\"" + match + "\"}"))
                    .andExpect(status().isCreated());
        }
        assertThat(jdbc.queryForList("SELECT coalesce(match_id::text, '-') || '|' || message FROM reports WHERE user_id = ? ORDER BY id",
                String.class, player.id())).containsExactly(mine + "|o enunciado está confuso", "-|o enunciado está confuso");
        mvc.perform(post("/api/reports").with(user(player)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"\"}")).andExpect(status().isBadRequest());
    }
}
