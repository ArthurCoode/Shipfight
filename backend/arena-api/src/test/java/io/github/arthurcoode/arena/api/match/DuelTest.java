package io.github.arthurcoode.arena.api.match;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.arthurcoode.arena.api.ApiTestSupport;
import io.github.arthurcoode.arena.api.auth.ArenaUser;
import io.github.arthurcoode.arena.api.rating.RatingService;
import io.github.arthurcoode.arena.api.submission.SubmissionService;
import io.github.arthurcoode.arena.core.scoring.RoundScore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Etapa 6: sala, convite, início sincronizado, isolamento entre os jogadores, W.O. e rating. */
@Timeout(value = 60, unit = TimeUnit.SECONDS)
class DuelTest extends ApiTestSupport {

    private static final BigDecimal[] WEIGHTS = {BigDecimal.ONE, BigDecimal.ONE, new BigDecimal("1.5")};
    private static final int[] TOTALS = {6, 14, 26};
    private static final int[] DURATIONS = {900, 900, 1200};

    @Autowired
    RoundScheduler scheduler;

    @Autowired
    SubmissionService submissions;

    @Autowired
    RatingService ratings;

    @Autowired
    TransactionTemplate tx;

    private final ObjectMapper json = new ObjectMapper();
    private ArenaUser host;
    private ArenaUser guest;
    private UUID match;

    @BeforeEach
    void room() throws Exception {
        host = newUser();
        guest = newUser();
        jdbc.update("UPDATE users SET display_name = 'Ana' WHERE id = ?", host.id());
        jdbc.update("UPDATE users SET display_name = 'Bia' WHERE id = ?", guest.id());
        match = UUID.fromString(json.readTree(mvc.perform(post("/api/matches").with(user(host)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kitId\":\"api-tarefas\",\"tier\":\"PLENO\",\"mode\":\"DUEL\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("matchId").asText());
    }

    // ---------- utilitários ----------

    private ResultActions call(ArenaUser who, String path) throws Exception {
        return mvc.perform(post(path).with(user(who)).with(csrf()));
    }

    private ResultActions start(ArenaUser who) throws Exception {
        return call(who, "/api/matches/" + match + "/start");
    }

    private ResultActions abandon(ArenaUser who) throws Exception {
        return call(who, "/api/matches/" + match + "/abandon");
    }

    private String code() {
        return jdbc.queryForObject("SELECT invite_code FROM matches WHERE id = ?", String.class, match);
    }

    private ResultActions join(ArenaUser who) throws Exception {
        return call(who, "/api/duels/" + code() + "/join");
    }

    private JsonNode read(ArenaUser who, String path) throws Exception {
        return json.readTree(mvc.perform(get(path).with(user(who))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private JsonNode snapshot(ArenaUser who) throws Exception {
        return read(who, "/api/matches/" + match);
    }

    /** Os dois entram e ficam prontos. O api-tarefas é de treino: "ranked" é ligado só no teste. */
    private void begin(boolean ranked) throws Exception {
        jdbc.update("UPDATE matches SET ranked = ? WHERE id = ?", ranked, match);
        join(guest).andExpect(status().isOk());
        start(host).andExpect(status().isOk());
        start(guest).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("ROUND_ACTIVE"));
    }

    private long submit(ArenaUser who, int round) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            out.putNextEntry(new ZipEntry("main.py"));
            out.closeEntry();
        }
        return submissions.submit(who, match, round, bytes.toByteArray(), clock.instant());
    }

    private void evaluate(long submission, int round, int passed) {
        Long job = jdbc.queryForObject("SELECT id FROM evaluation_jobs WHERE submission_id = ?", Long.class, submission);
        jdbc.update("UPDATE evaluation_jobs SET status = 'DONE', finished_at = ? WHERE id = ?",
                Timestamp.from(clock.instant()), job);
        jdbc.update("""
                INSERT INTO evaluation_results (job_id, passed, total, score, duration_ms, kit_version,
                  hidden_tests_hash, runtime_image, harness_version, submission_sha256)
                VALUES (?, ?, ?, ?, 1, '1.0.0', ?, 'img', '0.1.0', ?)
                """, job, passed, TOTALS[round - 1],
                new RoundScore(round, WEIGHTS[round - 1], passed, TOTALS[round - 1]).displayPoints(),
                "a".repeat(64), "0".repeat(64));
    }

    private void closeRound(int round, int elapsed) {
        clock.advance(Duration.ofSeconds(DURATIONS[round - 1] - elapsed));
        scheduler.tick();
        clock.advance(Duration.ofSeconds(10));
        scheduler.tick();
    }

    /** Joga a partida toda; na última rodada o host passa em {@code hostLast} e o convidado em {@code guestLast}. */
    private void playAll(int hostLast, int guestLast, int guestDelay) throws Exception {
        for (int round = 1; round <= 3; round++) {
            int total = TOTALS[round - 1];
            clock.advance(Duration.ofSeconds(60));
            evaluate(submit(host, round), round, round == 3 ? hostLast : total);
            clock.advance(Duration.ofSeconds(guestDelay));
            evaluate(submit(guest, round), round, round == 3 ? guestLast : total);
            closeRound(round, 60 + guestDelay);
        }
        assertThat(snapshot(host).get("state").asText()).isEqualTo("FINISHED");
    }

    private String result(ArenaUser who) {
        return jdbc.queryForObject("SELECT result FROM match_players WHERE match_id = ? AND user_id = ?",
                String.class, match, who.id());
    }

    private int ratingChanges() {
        return jdbc.queryForObject("SELECT count(*) FROM rating_changes WHERE match_id = ?", Integer.class, match);
    }

    private BigDecimal rating(ArenaUser who) {
        return jdbc.queryForObject("SELECT rating FROM ratings WHERE user_id = ? AND language = 'python' AND tier = 'PLENO'",
                BigDecimal.class, who.id());
    }

    /** Roda ao mesmo tempo e devolve o status HTTP de cada uma. */
    @SafeVarargs
    private static List<Integer> together(Callable<ResultActions>... calls) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(calls.length);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        for (Callable<ResultActions> call : calls) {
            futures.add(pool.submit(() -> {
                go.await();
                return call.call().andReturn().getResponse().getStatus();
            }));
        }
        go.countDown();
        List<Integer> codes = new ArrayList<>();
        for (Future<Integer> future : futures) {
            codes.add(future.get(30, TimeUnit.SECONDS));
        }
        pool.shutdown();
        return codes;
    }

    // ---------- sala e convite ----------

    @Test
    void conviteMostraASalaSemOcuparAVaga() throws Exception {
        assertThat(snapshot(host).get("inviteCode").asText()).hasSize(22).isEqualTo(code());

        JsonNode invite = read(guest, "/api/duels/" + code());
        assertThat(invite.get("hostName").asText()).isEqualTo("Ana");
        assertThat(invite.get("ranked").asBoolean()).as("kit de treino não vale rating").isFalse();
        assertThat(invite.get("joined").asBoolean()).isFalse();
        mvc.perform(get("/api/matches/{id}", match).with(user(guest))).andExpect(status().isNotFound());

        join(guest).andExpect(status().isOk()).andExpect(jsonPath("$.matchId").value(match.toString()));
        join(guest).andExpect(status().isOk());
        assertThat(snapshot(host).get("opponent").get("displayName").asText()).isEqualTo("Bia");
        assertThat(snapshot(guest).get("opponent").get("displayName").asText()).isEqualTo("Ana");
    }

    @Test
    void conviteInvalidoSemLoginOuSalaCheia() throws Exception {
        mvc.perform(get("/api/duels/naoexiste").with(user(guest))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVITE_NOT_FOUND"));
        mvc.perform(get("/api/duels/" + code())).andExpect(status().isUnauthorized());
        join(guest).andExpect(status().isOk());
        join(newUser()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUEL_FULL"));
    }

    @Test
    void entradasSimultaneasOcupamUmaVagaSo() throws Exception {
        List<ArenaUser> rivals = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            rivals.add(newUser());
        }
        @SuppressWarnings("unchecked")
        Callable<ResultActions>[] calls = rivals.stream()
                .map(rival -> (Callable<ResultActions>) () -> join(rival)).toArray(Callable[]::new);
        List<Integer> codes = together(calls);
        assertThat(codes).filteredOn(c -> c == 200).hasSize(1);
        assertThat(codes).filteredOn(c -> c == 409).hasSize(5);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM match_players WHERE match_id = ?", Integer.class, match))
                .isEqualTo(2);
    }

    /**
     * O teste acima depende do escalonamento. Este força a corrida: com a partida travada por outra
     * entrada em andamento, join() precisa ESPERAR e então ver a sala cheia.
     */
    @Test
    void entradaEsperaAOutraTerminarEEncontraASalaCheia() throws Exception {
        ArenaUser late = newUser();
        ExecutorService pool = Executors.newSingleThreadExecutor();
        Future<Integer> joining = tx.execute(s -> {
            jdbc.queryForList("SELECT 1 FROM matches WHERE id = ? FOR NO KEY UPDATE", match);
            Future<Integer> other = pool.submit(() -> join(late).andReturn().getResponse().getStatus());
            try {
                waitUntilSomeoneIsBlocked();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            jdbc.update("INSERT INTO match_players (match_id, user_id) VALUES (?, ?)", match, guest.id());
            return other;
        });
        assertThat(joining.get(30, TimeUnit.SECONDS)).isEqualTo(409);
        pool.shutdown();
    }

    // ---------- início sincronizado ----------

    @Test
    void soComecaComOsDoisProntosENoMesmoInstante() throws Exception {
        start(host).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUEL_WAITING_OPPONENT"));
        join(guest);
        start(host).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("CREATED"));
        start(host).andExpect(jsonPath("$.state").value("CREATED")); // clicar duas vezes não vale pelos dois
        assertThat(snapshot(guest).get("opponent").get("ready").asBoolean()).isTrue();
        mvc.perform(get("/api/matches/{id}/rounds/1/spec", match).with(user(host))).andExpect(status().isForbidden());

        clock.advance(Duration.ofSeconds(30));
        start(guest).andExpect(jsonPath("$.state").value("ROUND_ACTIVE"));
        assertThat(snapshot(host).get("round")).isEqualTo(snapshot(guest).get("round"));
        assertThat(snapshot(host).get("inviteCode").isNull()).as("convite some depois do início").isTrue();
        mvc.perform(get("/api/duels/" + code()).with(user(newUser()))).andExpect(status().is4xxClientError());
    }

    @Test
    void prontosAoMesmoTempoIniciamUmaVezSo() throws Exception {
        join(guest);
        assertThat(together(() -> start(host), () -> start(guest))).containsExactly(200, 200);
        assertThat(snapshot(host).get("state").asText()).isEqualTo("ROUND_ACTIVE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM match_rounds WHERE match_id = ?", Integer.class, match)).isOne();
    }

    // ---------- isolamento ----------

    @Test
    void adversarioNaoVePlacarAoVivoNemSubmissoes() throws Exception {
        begin(false);
        evaluate(submit(host, 1), 1, 5);

        assertThat(snapshot(host).get("myScore").decimalValue()).isEqualByComparingTo("83.33");
        JsonNode seenByGuest = snapshot(guest);
        assertThat(seenByGuest.get("myScore").decimalValue()).isEqualByComparingTo("0");
        assertThat(seenByGuest.get("opponent").get("score").decimalValue())
                .as("rodada aberta: nada do adversário aparece").isEqualByComparingTo("0");
        assertThat(seenByGuest.toString()).doesNotContain("83.33");
        assertThat(read(guest, "/api/matches/" + match + "/rounds/1/submissions")).isEmpty();

        closeRound(1, 0);
        assertThat(snapshot(guest).get("opponent").get("score").decimalValue())
                .as("rodada fechada: placar liberado").isEqualByComparingTo("83.33");
    }

    @Test
    void rodadaEsperaAAvaliacaoDosDois() throws Exception {
        begin(false);
        evaluate(submit(host, 1), 1, 6);
        long pending = submit(guest, 1);
        closeRound(1, 0);
        assertThat(snapshot(host).get("state").asText()).isEqualTo("ROUND_EVALUATING");
        evaluate(pending, 1, 6);
        scheduler.tick();
        assertThat(snapshot(host).get("currentRound").asInt()).isEqualTo(2);
    }

    // ---------- resultado e rating ----------

    @Test
    void vencedorResultadoDosDoisLadosERating() throws Exception {
        begin(true);
        playAll(26, 13, 10);

        assertThat(result(host)).isEqualTo("WIN");
        assertThat(result(guest)).isEqualTo("LOSS");
        JsonNode mine = read(host, "/api/matches/" + match + "/result");
        JsonNode theirs = read(guest, "/api/matches/" + match + "/result");
        assertThat(mine.get("finalScore").decimalValue()).isEqualByComparingTo("350");
        assertThat(mine.get("opponent").get("finalScore").decimalValue()).isEqualByComparingTo("275");
        assertThat(theirs.get("opponent").get("finalScore").decimalValue()).isEqualByComparingTo("350");
        assertThat(mine.get("decidedBy").asText()).isEqualTo("FINAL_SCORE");
        assertThat(mine.get("opponent").get("rounds").get(0).has("cases")).as("casos do adversário não saem").isFalse();

        assertThat(rating(host)).isGreaterThan(new BigDecimal("1500"));
        assertThat(rating(guest)).isLessThan(new BigDecimal("1500"));
        assertThat(mine.get("rating").get("after").decimalValue()).isEqualByComparingTo(rating(host));
        assertThat(read(host, "/api/me/ratings").get(0).get("games").asInt()).isOne();
        assertThat(read(host, "/api/matches").get(0).get("opponent").asText()).isEqualTo("Bia");

        scheduler.tick();
        assertThat(ratingChanges()).as("o agendador de novo não aplica o rating outra vez").isEqualTo(2);
    }

    @Test
    void agendadorConcorrenteAplicaORatingUmaVez() throws Exception {
        begin(true);
        for (int round = 1; round <= 2; round++) {
            closeRound(round, 0);
        }
        clock.advance(Duration.ofSeconds(1200));
        scheduler.tick();
        clock.advance(Duration.ofSeconds(10));
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<?>> ticks = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            ticks.add(pool.submit(scheduler::tick));
        }
        for (Future<?> tick : ticks) {
            tick.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();
        assertThat(result(host)).isEqualTo("DRAW");
        assertThat(ratingChanges()).isEqualTo(2);
        assertThat(rating(host)).as("empate entre iguais").isEqualByComparingTo("1500");
    }

    @Test
    void mesmoPlacarDesempataPeloTempo() throws Exception {
        begin(false);
        playAll(26, 26, 10);
        assertThat(result(host)).isEqualTo("WIN");
        assertThat(read(guest, "/api/matches/" + match + "/result").get("decidedBy").asText()).isEqualTo("SUBMISSION_TIME");
    }

    @Test
    void empateDeclarado() throws Exception {
        begin(false);
        playAll(26, 26, 0);
        assertThat(result(host)).isEqualTo("DRAW");
        assertThat(result(guest)).isEqualTo("DRAW");
    }

    @Test
    void kitDeTreinoNaoMexeNoRating() throws Exception {
        begin(false);
        playAll(26, 0, 10);
        assertThat(result(host)).isEqualTo("WIN");
        assertThat(ratingChanges()).isZero();
        assertThat(read(host, "/api/matches/" + match + "/result").get("rating").isNull()).isTrue();
    }

    @Test
    void ratingExigeATransacaoDaPartidaENaoAplicaDuasVezes() throws Exception {
        begin(true);
        assertThatThrownBy(() -> ratings.apply(match, "python", "PLENO", host.id(), guest.id(), 1, clock.instant()))
                .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
        Runnable apply = () -> tx.executeWithoutResult(s ->
                ratings.apply(match, "python", "PLENO", host.id(), guest.id(), 1, clock.instant()));
        apply.run();
        BigDecimal once = rating(host);
        assertThatThrownBy(apply::run).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(rating(host)).isEqualByComparingTo(once);
    }

    // ---------- abandono (seção 12.2) ----------

    @Test
    void abandonoDaWoAQuemTemSubmissaoValida() throws Exception {
        begin(true);
        submit(guest, 1); // válida, mesmo sem avaliação concluída
        abandon(host).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("ABANDONED"));

        assertThat(result(host)).isEqualTo("ABANDONED");
        assertThat(result(guest)).isEqualTo("WIN");
        assertThat(rating(guest)).isGreaterThan(rating(host));
        assertThat(snapshot(guest).get("opponent").get("result").asText()).isEqualTo("ABANDONED");
        abandon(guest).andExpect(status().isConflict());
    }

    @Test
    void abandonoSemSubmissaoDoOutroAnulaAPartida() throws Exception {
        begin(true);
        submit(host, 1); // a de quem abandona não conta
        abandon(host).andExpect(status().isOk());

        assertThat(result(host)).isEqualTo("ABANDONED");
        assertThat(result(guest)).isNull();
        assertThat(ratingChanges()).isZero();
    }

    @Test
    void abandonoSimultaneoTemUmSoDesistente() throws Exception {
        begin(true);
        submit(host, 1);
        submit(guest, 1);
        assertThat(together(() -> abandon(host), () -> abandon(guest))).containsExactlyInAnyOrder(200, 409);
        assertThat(List.of(result(host), result(guest))).containsExactlyInAnyOrder("WIN", "ABANDONED");
        assertThat(ratingChanges()).isEqualTo(2);
    }

    /** A submissão segura a linha do jogador; o abandono espera por ela e então dá o W.O. (sem deadlock). */
    @Test
    void submissaoEmAndamentoContaParaOWo() throws Exception {
        begin(true);
        ExecutorService pool = Executors.newSingleThreadExecutor();
        Future<Integer> quitting = tx.execute(s -> {
            jdbc.queryForList("SELECT 1 FROM match_players WHERE match_id = ? AND user_id = ? FOR UPDATE", match, guest.id());
            Future<Integer> abandon = pool.submit(() -> abandon(host).andReturn().getResponse().getStatus());
            try {
                waitUntilSomeoneIsBlocked();
                submit(guest, 1); // faz o INSERT com FK para a partida já travada pelo abandono
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            assertThat(abandon.isDone()).isFalse();
            return abandon;
        });
        assertThat(quitting.get(30, TimeUnit.SECONDS)).isEqualTo(200);
        pool.shutdown();
        assertThat(result(guest)).isEqualTo("WIN");
    }

    private void waitUntilSomeoneIsBlocked() throws InterruptedException {
        for (int i = 0; i < 200; i++) {
            Integer blocked = jdbc.queryForObject(
                    "SELECT count(*) FROM pg_stat_activity WHERE pg_backend_pid() = ANY (pg_blocking_pids(pid))", Integer.class);
            if (blocked != null && blocked > 0) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("a outra operação deveria estar esperando o lock");
    }

    @Test
    void cancelarASalaInvalidaOConvite() throws Exception {
        abandon(host).andExpect(status().isOk()).andExpect(jsonPath("$.state").value("ABANDONED"));
        assertThat(result(host)).as("sala cancelada não é desistência").isNull();
        join(guest).andExpect(status().isNotFound());
    }

    @Test
    void salaExpiraDepoisDeUmaHora() throws Exception {
        clock.advance(Duration.ofMinutes(59));
        scheduler.tick();
        assertThat(snapshot(host).get("state").asText()).isEqualTo("CREATED");
        clock.advance(Duration.ofMinutes(1));
        scheduler.tick();
        assertThat(snapshot(host).get("state").asText()).isEqualTo("ABANDONED");
        join(guest).andExpect(status().isNotFound());
    }

    @Test
    void noMaximoTresSalasAbertasMesmoSimultaneas() throws Exception {
        Callable<ResultActions> open = () -> mvc.perform(post("/api/matches").with(user(host)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"kitId\":\"api-tarefas\",\"tier\":\"PLENO\",\"mode\":\"DUEL\"}"));
        assertThat(together(open, open, open, open)).containsExactlyInAnyOrder(201, 201, 409, 409);
    }

    @Test
    void noMaximoTresPartidasEmAndamento() throws Exception {
        for (int i = 0; i < 4; i++) {
            String id = json.readTree(mvc.perform(post("/api/matches").with(user(host)).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"kitId\":\"api-tarefas\",\"tier\":\"PLENO\",\"mode\":\"SOLO_GHOST\"}"))
                    .andReturn().getResponse().getContentAsString()).get("matchId").asText();
            call(host, "/api/matches/" + id + "/start").andExpect(status().is(i < 3 ? 200 : 409));
        }
    }

    @Test
    void terceiroNaoAcessaODuelo() throws Exception {
        begin(false);
        ArenaUser intruder = newUser();
        for (String path : List.of("", "/result", "/events", "/rounds/1/spec", "/rounds/1/public-tests", "/rounds/1/submissions")) {
            mvc.perform(get("/api/matches/" + match + path).with(user(intruder))).andExpect(status().isNotFound());
        }
        start(intruder).andExpect(status().isNotFound());
        abandon(intruder).andExpect(status().isNotFound());
        assertThat(snapshot(host).get("state").asText()).isEqualTo("ROUND_ACTIVE");
    }
}
