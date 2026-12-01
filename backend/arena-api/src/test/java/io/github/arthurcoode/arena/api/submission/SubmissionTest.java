package io.github.arthurcoode.arena.api.submission;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.arthurcoode.arena.api.ApiTestSupport;
import io.github.arthurcoode.arena.api.auth.ArenaUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Partida e submissão (seções 6.2, 10.3, 14.3) com os critérios de aceite da Etapa 3. */
class SubmissionTest extends ApiTestSupport {

    private final ObjectMapper json = new ObjectMapper();
    private ArenaUser player;
    private UUID match;

    @BeforeEach
    void startMatch() throws Exception {
        player = newUser();
        String body = mvc.perform(post("/api/matches").with(user(player)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kitId\":\"api-tarefas\",\"tier\":\"JUNIOR\",\"mode\":\"SOLO_GHOST\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        match = UUID.fromString(json.readTree(body).get("matchId").asText());
        mvc.perform(post("/api/matches/{id}/start", match).with(user(player)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ROUND_ACTIVE"))
                .andExpect(jsonPath("$.currentRound").value(1));
    }

    // ---------- utilitários ----------

    private static byte[] zip(String... namesAndContents) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (int i = 0; i < namesAndContents.length; i += 2) {
                out.putNextEntry(new ZipEntry(namesAndContents[i]));
                out.write(namesAndContents[i + 1].getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static byte[] validZip() throws Exception {
        return zip("main.py", "print('oi')");
    }

    private ResultActions submit(ArenaUser who, int round, byte[] zip) throws Exception {
        return mvc.perform(multipart("/api/matches/{id}/rounds/{n}/submissions", match, round)
                .file(new MockMultipartFile("file", "solucao.zip", "application/zip", zip))
                .with(user(who)).with(csrf()));
    }

    private List<String> statuses(String sql) {
        return jdbc.queryForList(sql, String.class, match);
    }

    /** Jobs DESTA partida (o banco é compartilhado entre os testes). */
    private int jobsOfThisMatch() {
        return jdbc.queryForObject("SELECT count(*) FROM evaluation_jobs j JOIN submissions s "
                + "ON s.id = j.submission_id WHERE s.match_id = ?", Integer.class, match);
    }

    // ---------- fluxo principal ----------

    @Test
    void submissaoValidaResponde202ECriaOJobNaMesmaTransacao() throws Exception {
        submit(player, 1, validZip())
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.submissionId").isNumber());

        assertThat(statuses("SELECT status FROM submissions WHERE match_id = ?")).containsExactly("ACCEPTED");
        assertThat(statuses("SELECT j.status FROM evaluation_jobs j JOIN submissions s ON s.id = j.submission_id "
                + "WHERE s.match_id = ?")).containsExactly("PENDING");
    }

    @Test
    void novaSubmissaoCancelaOJobPendenteDaAnterior() throws Exception {
        submit(player, 1, validZip()).andExpect(status().isAccepted());
        submit(player, 1, zip("main.py", "print(2)")).andExpect(status().isAccepted());

        assertThat(statuses("SELECT j.status FROM evaluation_jobs j JOIN submissions s ON s.id = j.submission_id "
                + "WHERE s.match_id = ? ORDER BY s.id")).containsExactly("CANCELLED", "PENDING");
    }

    @Test
    void submissaoDepoisDoPrazoResponde409EFicaGravadaComoLate() throws Exception {
        clock.advance(Duration.ofSeconds(901)); // a rodada 1 dura 900 s

        submit(player, 1, validZip())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBMISSION_LATE"));

        assertThat(statuses("SELECT status FROM submissions WHERE match_id = ?")).containsExactly("LATE");
        assertThat(jobsOfThisMatch()).as("submissão atrasada nunca é avaliada para o placar").isZero();
    }

    @Test
    void atrasadasTemTetoDeGravacao() throws Exception {
        clock.advance(Duration.ofSeconds(901));
        for (int i = 0; i < 12; i++) {
            submit(player, 1, validZip()).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("SUBMISSION_LATE"));
        }
        assertThat(statuses("SELECT status FROM submissions WHERE match_id = ?")).hasSize(10);
    }

    @Test
    void zipMaliciosoResponde422EFicaGravadoComoRejectedSemJob() throws Exception {
        submit(player, 1, zip("main.py", "", "../../evil.py", "x = 1"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SUBMISSION_REJECTED"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.startsWith("INVALID_PATH")));

        assertThat(jdbc.queryForObject("SELECT status || ':' || reject_reason FROM submissions WHERE match_id = ?",
                String.class, match)).isEqualTo("REJECTED:INVALID_PATH");
        assertThat(jobsOfThisMatch()).isZero();
    }

    @Test
    void limiteDe10TentativasPorRodada() throws Exception {
        for (int i = 0; i < 10; i++) {
            submit(player, 1, zip("main.py", "print(" + i + ")")).andExpect(status().isAccepted());
        }
        submit(player, 1, validZip())
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("SUBMISSION_LIMIT"));
    }

    /** Sem o FOR UPDATE na linha do jogador, várias requisições veriam "9" ao mesmo tempo e passariam. */
    @Test
    void limiteResisteASubmissoesSimultaneas() throws Exception {
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(8);
        List<java.util.concurrent.Future<Integer>> results = new java.util.ArrayList<>();
        java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
        for (int i = 0; i < 15; i++) {
            byte[] zip = zip("main.py", "print(" + i + ")");
            results.add(pool.submit(() -> {
                go.await();
                return submit(player, 1, zip).andReturn().getResponse().getStatus();
            }));
        }
        go.countDown();
        List<Integer> codes = new java.util.ArrayList<>();
        for (var result : results) {
            codes.add(result.get(30, java.util.concurrent.TimeUnit.SECONDS));
        }
        pool.shutdown();

        assertThat(codes).filteredOn(code -> code == 202).hasSize(10);
        assertThat(codes).filteredOn(code -> code == 429).hasSize(5);
        assertThat(statuses("SELECT status FROM submissions WHERE match_id = ?")).hasSize(10);
        assertThat(statuses("SELECT j.status FROM evaluation_jobs j JOIN submissions s ON s.id = j.submission_id "
                + "WHERE s.match_id = ? AND j.status = 'PENDING'")).as("só a última fica na fila").hasSize(1);
    }

    @Test
    void rodadaQueNaoComecouEPartidaDeOutroJogador() throws Exception {
        submit(player, 2, validZip())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROUND_NOT_STARTED"));

        ArenaUser intruder = newUser();
        submit(intruder, 1, validZip())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MATCH_NOT_FOUND"));
        mvc.perform(get("/api/matches/{id}", match).with(user(intruder))).andExpect(status().isNotFound());
        mvc.perform(get("/api/matches/{id}/rounds/1/submissions", match).with(user(intruder)))
                .andExpect(status().isNotFound());
    }

    @Test
    void listaDeSubmissoesMostraAFilaENuncaOStderr() throws Exception {
        submit(player, 1, validZip()).andExpect(status().isAccepted());

        String body = mvc.perform(get("/api/matches/{id}/rounds/1/submissions", match).with(user(player)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode first = json.readTree(body).get(0);
        assertThat(first.get("status").asText()).isEqualTo("ACCEPTED");
        assertThat(first.get("evaluation").get("status").asText()).isEqualTo("QUEUED");
        assertThat(body).doesNotContain("stderr").doesNotContain("content");
    }

    // ---------- partida ----------

    @Test
    void prazoDaRodadaEDefinidoPeloServidor() throws Exception {
        mvc.perform(get("/api/matches/{id}", match).with(user(player)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serverTime").value("2026-11-29T18:00:00Z"))
                .andExpect(jsonPath("$.round.number").value(1))
                .andExpect(jsonPath("$.round.endsAt").value("2026-11-29T18:15:00Z"));
    }

    @Test
    void enunciadoETestesPublicosSoSaemQuandoARodadaComeca() throws Exception {
        mvc.perform(get("/api/matches/{id}/rounds/1/spec", match).with(user(player))
                        .accept("application/json", "text/markdown")) // o Accept que o frontend manda
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Rodada 1")));
        mvc.perform(get("/api/matches/{id}/rounds/1/public-tests", match).with(user(player)))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("pub_r1_")));
        mvc.perform(get("/api/matches/{id}/rounds/3/spec", match).with(user(player)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ROUND_NOT_STARTED"));
        mvc.perform(get("/api/matches/{id}/rounds/3/public-tests", match).with(user(player)))
                .andExpect(status().isForbidden());
    }

    @Test
    void transicoesInvalidasViram409EDesistenciaFecha() throws Exception {
        mvc.perform(post("/api/matches/{id}/start", match).with(user(player)).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));

        mvc.perform(post("/api/matches/{id}/abandon", match).with(user(player)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ABANDONED"));
        submit(player, 1, validZip())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROUND_NOT_ACTIVE"));
    }

    @Test
    void kitsEStarterSemTestes() throws Exception {
        mvc.perform(get("/api/kits"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("api-tarefas"))
                .andExpect(jsonPath("$[0].rounds.length()").value(3));
        byte[] starter = mvc.perform(get("/api/kits/api-tarefas/starter.zip"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        String entries = new String(starter, StandardCharsets.ISO_8859_1);
        assertThat(entries).contains("main.py").contains("tasks.py").doesNotContain(".jsonl");
    }
}
