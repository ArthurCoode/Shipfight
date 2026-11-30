package io.github.arthurcoode.arena.api.events;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.arthurcoode.arena.api.ApiTestSupport;
import io.github.arthurcoode.arena.api.auth.ArenaUser;
import io.github.arthurcoode.arena.api.submission.SubmissionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.io.ByteArrayOutputStream;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SSE de ponta a ponta, por HTTP de verdade (seção 14.4): conecta com o cookie de sessão (como o
 * EventSource do navegador), recebe o snapshot, e recebe os eventos de início de rodada e de
 * avaliação concluída. O último vem do NOTIFY do PostgreSQL, o mesmo que o worker emite.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Timeout(value = 60, unit = TimeUnit.SECONDS)
class SseHttpTest extends ApiTestSupport {

    @LocalServerPort
    int port;

    @Autowired
    SubmissionService submissions;

    private final ObjectMapper json = new ObjectMapper();
    private final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    private final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).build();

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private String xsrf() {
        return cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> cookie.getName().equals("XSRF-TOKEN")).map(HttpCookie::getValue).findFirst().orElseThrow();
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        return http.send(HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json")
                .header("X-XSRF-TOKEN", xsrf()).POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    /** Lê o stream SSE numa thread e devolve as linhas "event:..." numa fila. */
    private BlockingQueue<String> listen(UUID match) {
        BlockingQueue<String> lines = new LinkedBlockingQueue<>();
        http.sendAsync(HttpRequest.newBuilder(uri("/api/matches/" + match + "/events"))
                        .header("Accept", "text/event-stream").GET().build(),
                HttpResponse.BodyHandlers.ofLines())
                .thenAccept(response -> response.body().forEach(line -> {
                    if (line.startsWith("event:") || line.startsWith("data:")) {
                        lines.add(line);
                    }
                }));
        return lines;
    }

    /** Espera um evento com esse nome e devolve a linha "data:" que vem logo depois. */
    private String await(BlockingQueue<String> lines, String event) throws InterruptedException {
        while (true) {
            String line = lines.poll(20, TimeUnit.SECONDS);
            assertThat(line).as("evento '%s' não chegou", event).isNotNull();
            if (line.equals("event:" + event)) {
                return lines.poll(5, TimeUnit.SECONDS);
            }
        }
    }

    @Test
    void navegadorRecebeSnapshotInicioDeRodadaEAvaliacaoConcluida() throws Exception {
        http.send(HttpRequest.newBuilder(uri("/api/auth/csrf")).GET().build(), HttpResponse.BodyHandlers.discarding());
        String email = "sse-" + UUID.randomUUID() + "@arena.dev";
        post("/api/auth/register", "{\"email\":\"" + email + "\",\"displayName\":\"Sse\",\"password\":\"senha-forte-123\"}");
        post("/api/auth/login", "{\"email\":\"" + email + "\",\"password\":\"senha-forte-123\"}");
        long userId = json.readTree(http.send(HttpRequest.newBuilder(uri("/api/me")).GET().build(),
                HttpResponse.BodyHandlers.ofString()).body()).get("id").asLong();
        UUID match = UUID.fromString(json.readTree(post("/api/matches",
                "{\"kitId\":\"api-tarefas\",\"tier\":\"JUNIOR\",\"mode\":\"SOLO_GHOST\"}").body()).get("matchId").asText());

        BlockingQueue<String> events = listen(match);
        assertThat(await(events, "match.state")).contains("\"state\":\"CREATED\"");

        post("/api/matches/" + match + "/start", "");
        assertThat(await(events, "round.started")).contains("\"number\":1");
        assertThat(await(events, "match.state")).contains("\"state\":\"ROUND_ACTIVE\"");

        // Uma submissão aceita, e o "worker" grava o resultado e emite o NOTIFY, como o real faz.
        long submission = submissions.submit(new ArenaUser(userId, email, "Sse", null), match, 1, zip(), clock.instant());
        assertThat(await(events, "submission.received")).contains("\"submissionId\":" + submission);
        Long job = jdbc.queryForObject("SELECT id FROM evaluation_jobs WHERE submission_id = ?", Long.class, submission);
        jdbc.update("UPDATE evaluation_jobs SET status = 'DONE', finished_at = ? WHERE id = ?",
                Timestamp.from(Instant.now()), job);
        Long result = jdbc.queryForObject("""
                INSERT INTO evaluation_results (job_id, passed, total, score, duration_ms, kit_version, hidden_tests_hash,
                  runtime_image, harness_version, submission_sha256, stderr_excerpt)
                VALUES (?, 5, 6, 83.33, 1, '1.0.0', ?, 'img', '0.1.0', ?, 'segredo') RETURNING id
                """, Long.class, job, "a".repeat(64), "0".repeat(64));
        jdbc.update("INSERT INTO test_case_results (result_id, position, case_name, case_round, status, duration_ms) "
                + "VALUES (?, 0, 'r1_rejeita_titulo_vazio', 1, 'FAILED', 1)", result);
        jdbc.queryForObject("SELECT pg_notify('evaluation_done', ?)", Object.class, String.valueOf(job));

        String completed = await(events, "evaluation.completed");
        assertThat(completed).contains("\"passed\":5").contains("\"total\":6").contains("r1_rejeita_titulo_vazio");
        assertThat(completed).as("nunca o stderr (ADR 0023)").doesNotContain("segredo");
    }

    private static byte[] zip() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            out.putNextEntry(new ZipEntry("main.py"));
            out.closeEntry();
        }
        return bytes.toByteArray();
    }
}
