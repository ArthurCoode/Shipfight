package io.github.arthurcoode.arena.api.match;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.arthurcoode.arena.api.ApiTestSupport;
import io.github.arthurcoode.arena.api.auth.ArenaUser;
import io.github.arthurcoode.arena.api.submission.SubmissionService;
import io.github.arthurcoode.arena.core.scoring.RoundScore;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Etapa 4: a partida avança SOZINHA pelo relógio do servidor (seção 12.1). Os testes dirigem o
 * tempo com {@code clock.advance()} e chamam {@code scheduler.tick()} como o @Scheduled faria.
 * O worker é simulado gravando o resultado direto no banco (o worker real tem testes próprios).
 */
class MatchFlowTest extends ApiTestSupport {

    private static final BigDecimal[] WEIGHTS = {BigDecimal.ONE, BigDecimal.ONE, new BigDecimal("1.5")};

    @Autowired
    RoundScheduler scheduler;

    @Autowired
    SubmissionService submissions;

    @Autowired
    MeterRegistry meters;

    private final ObjectMapper json = new ObjectMapper();
    private ArenaUser player;

    @BeforeEach
    void setUp() {
        player = newUser();
        // Fantasmas reais gravados por outros testes não devem interferir na escolha.
        jdbc.update("UPDATE matches SET ghost_run_id = NULL WHERE ghost_run_id IN (SELECT id FROM ghost_runs WHERE NOT is_synthetic)");
        jdbc.update("DELETE FROM ghost_runs WHERE NOT is_synthetic");
    }

    // ---------- utilitários ----------

    private UUID newMatch(String tier) throws Exception {
        String body = mvc.perform(post("/api/matches").with(user(player)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kitId\":\"api-tarefas\",\"tier\":\"" + tier + "\",\"mode\":\"SOLO_GHOST\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID match = UUID.fromString(json.readTree(body).get("matchId").asText());
        mvc.perform(post("/api/matches/{id}/start", match).with(user(player)).with(csrf())).andExpect(status().isOk());
        return match;
    }

    private long submit(UUID match, int round) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            out.putNextEntry(new ZipEntry("main.py"));
            out.write(("print(" + System.nanoTime() + ")").getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
        String body = mvc.perform(multipart("/api/matches/{id}/rounds/{n}/submissions", match, round)
                        .file(new MockMultipartFile("file", "s.zip", "application/zip", bytes.toByteArray()))
                        .with(user(player)).with(csrf()))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("submissionId").asLong();
    }

    /** Faz o papel do worker: job DONE + resultado + casos, no instante atual do relógio. */
    private void completeEvaluation(long submissionId, int round, int passed, int total) {
        Long job = jdbc.queryForObject("SELECT id FROM evaluation_jobs WHERE submission_id = ?", Long.class, submissionId);
        jdbc.update("UPDATE evaluation_jobs SET status = 'DONE', attempts = 1, finished_at = ? WHERE id = ?",
                Timestamp.from(clock.instant()), job);
        BigDecimal score = new RoundScore(round, WEIGHTS[round - 1], passed, total).displayPoints();
        Long result = jdbc.queryForObject("""
                INSERT INTO evaluation_results (job_id, passed, total, score, duration_ms, kit_version,
                  hidden_tests_hash, runtime_image, harness_version, submission_sha256, stderr_excerpt)
                VALUES (?, ?, ?, ?, 1, '1.0.0', ?, 'img', '0.1.0', ?, 'segredo do jogador') RETURNING id
                """, Long.class, job, passed, total, score, "a".repeat(64), "0".repeat(64));
        for (int i = 0; i < total; i++) {
            jdbc.update("INSERT INTO test_case_results (result_id, position, case_name, case_round, status, duration_ms) "
                    + "VALUES (?, ?, ?, ?, ?, 1)", result, i, "caso_" + i, 1, i < passed ? "PASSED" : "FAILED");
        }
    }

    /** Como {@link #completeEvaluation}, mas com nomes/rodadas/status de caso escolhidos: {nome, rodada, status}. */
    private void completeWithCases(long submissionId, int round, String[]... cases) {
        Long job = jdbc.queryForObject("SELECT id FROM evaluation_jobs WHERE submission_id = ?", Long.class, submissionId);
        jdbc.update("UPDATE evaluation_jobs SET status = 'DONE', attempts = 1, finished_at = ? WHERE id = ?",
                Timestamp.from(clock.instant()), job);
        int passed = (int) java.util.Arrays.stream(cases).filter(c -> c[2].equals("PASSED")).count();
        Long result = jdbc.queryForObject("""
                INSERT INTO evaluation_results (job_id, passed, total, score, duration_ms, kit_version,
                  hidden_tests_hash, runtime_image, harness_version, submission_sha256)
                VALUES (?, ?, ?, ?, 1, '1.0.0', ?, 'img', '0.1.0', ?) RETURNING id
                """, Long.class, job, passed, cases.length,
                new RoundScore(round, WEIGHTS[round - 1], passed, cases.length).displayPoints(), "a".repeat(64), "0".repeat(64));
        for (int i = 0; i < cases.length; i++) {
            jdbc.update("INSERT INTO test_case_results (result_id, position, case_name, case_round, status, duration_ms) "
                    + "VALUES (?, ?, ?, ?, ?, 1)", result, i, cases[i][0], Integer.parseInt(cases[i][1]), cases[i][2]);
        }
    }

    private JsonNode snapshot(UUID match) throws Exception {
        return json.readTree(mvc.perform(get("/api/matches/{id}", match).with(user(player)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private String state(UUID match) throws Exception {
        JsonNode snapshot = snapshot(match);
        return snapshot.get("state").asText() + (snapshot.get("currentRound").isNull() ? "" : "(" + snapshot.get("currentRound").asInt() + ")");
    }

    private void advanceAndTick(Duration duration) {
        clock.advance(duration);
        scheduler.tick();
    }

    /** Joga uma rodada inteira: submete aos 60 s, o "worker" avalia, o prazo vence, +10 s. */
    private void playRound(UUID match, int round, int passed, int total, Duration roundDuration) throws Exception {
        clock.advance(Duration.ofSeconds(60));
        long submission = submit(match, round);
        clock.advance(Duration.ofSeconds(2));
        completeEvaluation(submission, round, passed, total);
        advanceAndTick(roundDuration.minusSeconds(62)); // prazo vencido → avaliando
        assertThat(state(match)).isEqualTo("ROUND_EVALUATING(" + round + ")");
        advanceAndTick(Duration.ofSeconds(10));         // intervalo entre rodadas
    }

    // ---------- partida completa ----------

    @Test
    void partidaCompletaSemIntervencaoManual() throws Exception {
        UUID match = newMatch("JUNIOR");
        assertThat(snapshot(match).get("ghost").get("displayName").asText()).isEqualTo("Fantasma de referência");

        playRound(match, 1, 6, 6, Duration.ofSeconds(900));
        assertThat(state(match)).isEqualTo("ROUND_ACTIVE(2)");
        playRound(match, 2, 14, 14, Duration.ofSeconds(900));
        assertThat(state(match)).isEqualTo("ROUND_ACTIVE(3)");
        playRound(match, 3, 20, 26, Duration.ofSeconds(1200));

        JsonNode snapshot = snapshot(match);
        assertThat(snapshot.get("state").asText()).isEqualTo("FINISHED");
        // 100 + 100 + 150 × 20/26 = 315,384... → 315,38 (arredonda só no final)
        assertThat(snapshot.get("myScore").decimalValue()).isEqualByComparingTo("315.38");
        assertThat(snapshot.get("result").asText()).isEqualTo("LOSS"); // o fantasma de referência faz 350
        assertThat(snapshot.get("ghost").get("finalScore").decimalValue()).isEqualByComparingTo("350.00");

        JsonNode result = json.readTree(mvc.perform(get("/api/matches/{id}/result", match).with(user(player)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(result.get("finalScore").decimalValue()).isEqualByComparingTo("315.38");
        assertThat(result.get("maxScore").decimalValue()).isEqualByComparingTo("350");
        assertThat(result.get("decidedBy").asText()).isEqualTo("FINAL_SCORE");
        assertThat(result.get("rounds")).hasSize(3);
        assertThat(result.get("rounds").get(2).get("passed").asInt()).isEqualTo(20);
        assertThat(result.get("rounds").get(2).get("cases")).hasSize(26);
        assertThat(result.toString()).as("nunca o stderr do jogador (ADR 0023)").doesNotContain("segredo");

        // A partida terminada vira um fantasma real (seção 12.3), que passa a ser o preferido.
        assertThat(jdbc.queryForObject("SELECT final_score FROM ghost_runs WHERE source_match_id = ?",
                BigDecimal.class, match)).isEqualByComparingTo("315.38");
        UUID next = newMatch("JUNIOR");
        assertThat(snapshot(next).get("ghost").get("displayName").asText()).startsWith("Fantasma #");
        assertThat(snapshot(next).get("ghost").get("events")).hasSize(3);
        assertThat(snapshot(next).get("ghost").get("finalScore").isNull())
                .as("o placar do fantasma só aparece no fim; antes, o cliente revela os eventos pelo relógio").isTrue();
    }

    @Test
    void empateNoPlacarDecidePeloTempoDeSubmissao() throws Exception {
        UUID match = newMatch("JUNIOR"); // fantasma de referência: 350, submete a 90% de cada rodada
        playRound(match, 1, 6, 6, Duration.ofSeconds(900));
        playRound(match, 2, 14, 14, Duration.ofSeconds(900));
        playRound(match, 3, 26, 26, Duration.ofSeconds(1200));

        JsonNode result = json.readTree(mvc.perform(get("/api/matches/{id}/result", match).with(user(player)))
                .andReturn().getResponse().getContentAsString());
        assertThat(result.get("finalScore").decimalValue()).isEqualByComparingTo("350.00");
        assertThat(result.get("result").asText()).isEqualTo("WIN");
        assertThat(result.get("decidedBy").asText()).isEqualTo("SUBMISSION_TIME");
    }

    // ---------- prazos ----------

    @Test
    void rodadaSoAvancaDepoisDoIntervaloEDaAvaliacao() throws Exception {
        UUID match = newMatch("PLENO");
        clock.advance(Duration.ofSeconds(100));
        long submission = submit(match, 1);

        advanceAndTick(Duration.ofSeconds(800));               // exatamente no prazo
        assertThat(state(match)).isEqualTo("ROUND_EVALUATING(1)");
        advanceAndTick(Duration.ofSeconds(10));                // intervalo cumprido, mas avaliação pendente
        assertThat(state(match)).isEqualTo("ROUND_EVALUATING(1)");
        completeEvaluation(submission, 1, 3, 6);
        scheduler.tick();
        assertThat(state(match)).isEqualTo("ROUND_ACTIVE(2)");

        JsonNode round2 = snapshot(match).get("round");
        assertThat(Instant.parse(round2.get("startsAt").asText())).isEqualTo(clock.instant());
        assertThat(Instant.parse(round2.get("endsAt").asText())).isEqualTo(clock.instant().plusSeconds(900));
        assertThat(snapshot(match).get("myRounds").get(0).get("points").decimalValue()).isEqualByComparingTo("50.00");
    }

    @Test
    void avaliacaoQueNaoTerminaFechaARodadaComZeroParaSempre() throws Exception {
        UUID match = newMatch("SENIOR");
        clock.advance(Duration.ofSeconds(30));
        long submission = submit(match, 1);
        double timeoutsBefore = meters.counter("arena_rounds_evaluation_timeout").count();

        advanceAndTick(Duration.ofSeconds(870));               // prazo
        advanceAndTick(Duration.ofSeconds(119));               // ainda dentro dos 120 s de avaliação
        assertThat(state(match)).isEqualTo("ROUND_EVALUATING(1)");
        advanceAndTick(Duration.ofSeconds(1));                 // ends_at + 120 s: fecha mesmo sem resultado
        assertThat(state(match)).isEqualTo("ROUND_ACTIVE(2)");
        assertThat(meters.counter("arena_rounds_evaluation_timeout").count()).isEqualTo(timeoutsBefore + 1);

        clock.advance(Duration.ofSeconds(5));
        completeEvaluation(submission, 1, 6, 6);               // o worker termina DEPOIS do fechamento
        JsonNode first = snapshot(match).get("myRounds").get(0);
        assertThat(first.get("evaluation").asText()).isEqualTo("RUNNER_ABORTED");
        assertThat(first.get("points").decimalValue()).as("o placar da rodada congelou no fechamento").isEqualByComparingTo("0");
    }

    @Test
    void rodadaSemSubmissaoValeZeroEAPartidaTerminaSozinha() throws Exception {
        UUID match = newMatch("PLENO");
        for (int round = 1; round <= 3; round++) {
            advanceAndTick(Duration.ofSeconds(round == 3 ? 1200 : 900));
            advanceAndTick(Duration.ofSeconds(10));
        }
        JsonNode snapshot = snapshot(match);
        assertThat(snapshot.get("state").asText()).isEqualTo("FINISHED");
        assertThat(snapshot.get("myScore").decimalValue()).isEqualByComparingTo("0");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ghost_runs WHERE source_match_id = ?", Integer.class, match))
                .as("partida com 0 pontos não vira fantasma").isZero();
    }

    @Test
    void submissaoRecebidaAntesDoPrazoValeMesmoComARodadaJaFechada() throws Exception {
        UUID match = newMatch("JUNIOR");
        Instant endsAt = Instant.parse(snapshot(match).get("round").get("endsAt").asText());
        advanceAndTick(Duration.ofSeconds(900));
        assertThat(state(match)).isEqualTo("ROUND_EVALUATING(1)");

        long accepted = submissions.submit(player, match, 1, zip(), endsAt.minusSeconds(1));
        assertThat(jdbc.queryForObject("SELECT status FROM submissions WHERE id = ?", String.class, accepted))
                .isEqualTo("ACCEPTED");
    }

    // ---------- concorrência ----------

    /** Várias execuções simultâneas do agendador (ex.: duas instâncias da API) avançam UMA vez. */
    @Test
    void agendadorConcorrenteAvancaCadaPartidaUmaVezSo() throws Exception {
        UUID match = newMatch("JUNIOR");
        clock.advance(Duration.ofSeconds(900));
        runConcurrently(8, scheduler::tick);
        assertThat(state(match)).isEqualTo("ROUND_EVALUATING(1)");

        clock.advance(Duration.ofSeconds(10));
        runConcurrently(8, scheduler::tick);
        assertThat(state(match)).isEqualTo("ROUND_ACTIVE(2)");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM match_rounds WHERE match_id = ?", Integer.class, match))
                .isEqualTo(2);
    }

    // ---------- feedback (Etapa 5) ----------

    /**
     * Regressão = caso que passava na avaliação que VALEU na rodada anterior e falha agora. Aparece
     * na lista de submissões da rodada e no resultado final, junto com as dicas do hints.yaml.
     */
    @Test
    void feedbackApontaRegressaoEDicaSemRevelarOEsperado() throws Exception {
        UUID match = newMatch("JUNIOR");
        clock.advance(Duration.ofSeconds(30));
        long first = submit(match, 1);
        completeWithCases(first, 1, new String[] {"r1_rejeita_titulo_vazio", "1", "PASSED"},
                new String[] {"r1_rejeita_titulo_so_espacos", "1", "PASSED"});
        advanceAndTick(Duration.ofSeconds(870));
        advanceAndTick(Duration.ofSeconds(10));
        assertThat(state(match)).isEqualTo("ROUND_ACTIVE(2)");

        clock.advance(Duration.ofSeconds(30));
        long second = submit(match, 2);
        completeWithCases(second, 2, new String[] {"r1_rejeita_titulo_vazio", "1", "PASSED"},
                new String[] {"r1_rejeita_titulo_so_espacos", "1", "FAILED"},
                new String[] {"r2_filtra_por_done", "2", "FAILED"},
                new String[] {"r2_filtro_sem_resultado", "2", "TIMEOUT"});

        JsonNode submissions = json.readTree(mvc.perform(get("/api/matches/{id}/rounds/2/submissions", match)
                .with(user(player))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        JsonNode feedback = submissions.get(0).get("evaluation").get("feedback");
        assertThat(feedback).extracting(m -> m.get("type").asText())
                .containsExactly("REGRESSION", "TIMEOUT", "HINT");
        assertThat(feedback.get(0).get("caseName").asText()).isEqualTo("r1_rejeita_titulo_so_espacos");
        assertThat(feedback.get(1).get("text").asText())
                .isEqualTo("O caso `r2_filtro_sem_resultado` excedeu 2000 ms. Verifique laços sem condição de saída.");
        assertThat(feedback.get(2).get("text").asText())
                .isEqualTo("Dica para `r2_filtra_por_done`: Confira se o filtro compara o status exato de cada tarefa.");

        // Termina a partida e confere o mesmo feedback no resultado final.
        advanceAndTick(Duration.ofSeconds(870));
        advanceAndTick(Duration.ofSeconds(10));
        advanceAndTick(Duration.ofSeconds(1200));
        advanceAndTick(Duration.ofSeconds(10));
        JsonNode result = json.readTree(mvc.perform(get("/api/matches/{id}/result", match).with(user(player)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(result.get("rounds").get(0).get("feedback")).extracting(m -> m.get("type").asText())
                .containsExactly("ALL_PASSED");
        assertThat(result.get("rounds").get(1).get("feedback")).extracting(m -> m.get("type").asText())
                .containsExactly("REGRESSION", "TIMEOUT", "HINT");
        assertThat(result.get("rounds").get(2).get("feedback")).as("rodada sem submissão: sem mensagens").isEmpty();
    }

    @Test
    void historicoMostraAsPartidasDoJogador() throws Exception {
        UUID match = newMatch("SENIOR");
        JsonNode history = json.readTree(mvc.perform(get("/api/matches").with(user(player)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(history).hasSize(1);
        assertThat(history.get(0).get("id").asText()).isEqualTo(match.toString());
        assertThat(history.get(0).get("kitTitle").asText()).isEqualTo("API de Tarefas");

        mvc.perform(get("/api/matches/{id}/result", match).with(user(player))).andExpect(status().isConflict());
    }

    private static byte[] zip() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            out.putNextEntry(new ZipEntry("main.py"));
            out.closeEntry();
        }
        return bytes.toByteArray();
    }

    private static void runConcurrently(int threads, Runnable task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                go.await();
                task.run();
                return null;
            }));
        }
        go.countDown();
        for (Future<?> future : futures) {
            future.get(30, TimeUnit.SECONDS); // propaga exceção se alguma execução "vazar" um conflito
        }
        pool.shutdown();
    }
}
