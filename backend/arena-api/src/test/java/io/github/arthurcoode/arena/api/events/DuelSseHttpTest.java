package io.github.arthurcoode.arena.api.events;

import com.fasterxml.jackson.databind.JsonNode;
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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Duas sessões HTTP de verdade no mesmo duelo, cada uma com seu cookie e seu SSE: os eventos da
 * partida chegam às duas, e os de um jogador só chegam a ele.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Timeout(value = 60, unit = TimeUnit.SECONDS)
class DuelSseHttpTest extends ApiTestSupport {

    @LocalServerPort
    int port;

    @Autowired
    SubmissionService submissions;

    private final ObjectMapper json = new ObjectMapper();

    private final class Session {
        final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).build();
        final BlockingQueue<String> lines = new LinkedBlockingQueue<>();
        final ArenaUser user;

        Session(String name) throws Exception {
            get("/api/auth/csrf");
            String email = name + "-" + UUID.randomUUID() + "@arena.dev";
            post("/api/auth/register", "{\"email\":\"" + email + "\",\"displayName\":\"" + name
                    + "\",\"password\":\"senha-forte-123\"}");
            post("/api/auth/login", "{\"email\":\"" + email + "\",\"password\":\"senha-forte-123\"}");
            user = new ArenaUser(json.readTree(get("/api/me")).get("id").asLong(), email, name, null);
        }

        private URI uri(String path) {
            return URI.create("http://localhost:" + port + path);
        }

        String get(String path) throws Exception {
            return http.send(HttpRequest.newBuilder(uri(path)).GET().build(), HttpResponse.BodyHandlers.ofString()).body();
        }

        JsonNode post(String path, String body) throws Exception {
            String token = cookies.getCookieStore().getCookies().stream()
                    .filter(c -> c.getName().equals("XSRF-TOKEN")).map(HttpCookie::getValue).findFirst().orElseThrow();
            return json.readTree(http.send(HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json")
                    .header("X-XSRF-TOKEN", token).POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                    HttpResponse.BodyHandlers.ofString()).body());
        }

        void listen(UUID match) {
            http.sendAsync(HttpRequest.newBuilder(uri("/api/matches/" + match + "/events")).GET().build(),
                    HttpResponse.BodyHandlers.ofLines())
                    .thenAccept(r -> r.body().filter(l -> l.startsWith("event:") || l.startsWith("data:")).forEach(lines::add));
        }

        /** Lê até o evento e devolve tudo o que foi recebido até ele, inclusive. */
        List<String> until(String event) throws InterruptedException {
            List<String> seen = new ArrayList<>();
            while (true) {
                String line = lines.poll(20, TimeUnit.SECONDS);
                assertThat(line).as("evento '%s' não chegou; recebidos: %s", event, seen).isNotNull();
                seen.add(line);
                if (line.equals("event:" + event)) {
                    seen.add(lines.poll(5, TimeUnit.SECONDS));
                    return seen;
                }
            }
        }
    }

    @Test
    void cadaSessaoRecebeSoOQueEDela() throws Exception {
        Session ana = new Session("Ana");
        Session bia = new Session("Bia");
        UUID match = UUID.fromString(ana.post("/api/matches",
                "{\"kitId\":\"api-tarefas\",\"tier\":\"JUNIOR\",\"mode\":\"DUEL\"}").get("matchId").asText());
        ana.listen(match);
        ana.until("match.state");
        String code = json.readTree(ana.get("/api/matches/" + match)).get("inviteCode").asText();
        bia.post("/api/duels/" + code + "/join", "");
        assertThat(ana.until("match.state").getLast()).as("quem espera vê o adversário entrar").contains("\"displayName\":\"Bia\"");

        bia.listen(match);
        bia.until("match.state");
        ana.post("/api/matches/" + match + "/start", "");
        assertThat(bia.until("match.state").getLast()).contains("\"ready\":true");
        bia.post("/api/matches/" + match + "/start", "");
        assertThat(ana.until("round.started").getLast()).as("mesmo início e mesmo prazo")
                .isEqualTo(bia.until("round.started").getLast());

        long submission = submissions.submit(ana.user, match, 1, zip(), clock.instant());
        ana.until("submission.received");
        Long job = jdbc.queryForObject("SELECT id FROM evaluation_jobs WHERE submission_id = ?", Long.class, submission);
        jdbc.update("UPDATE evaluation_jobs SET status = 'DONE', finished_at = ? WHERE id = ?",
                Timestamp.from(clock.instant()), job);
        jdbc.update("""
                INSERT INTO evaluation_results (job_id, passed, total, score, duration_ms, kit_version, hidden_tests_hash,
                  runtime_image, harness_version, submission_sha256)
                VALUES (?, 5, 6, 83.33, 1, '1.0.0', ?, 'img', '0.1.0', ?)
                """, job, "a".repeat(64), "0".repeat(64));
        jdbc.queryForObject("SELECT pg_notify('evaluation_done', ?)", Object.class, String.valueOf(job));
        ana.until("evaluation.completed");

        // Evento para as duas: o que Bia recebeu ATÉ ele não pode ter nada da submissão da Ana.
        ana.post("/api/matches/" + match + "/abandon", "");
        List<String> seenByBia = new ArrayList<>();
        do {
            seenByBia.addAll(bia.until("match.state"));
        } while (!seenByBia.getLast().contains("ABANDONED"));
        assertThat(seenByBia).doesNotContain("event:submission.received", "event:evaluation.completed");
        assertThat(String.join("\n", seenByBia.subList(0, seenByBia.size() - 1)))
                .as("nem o placar ao vivo").doesNotContain("83.33");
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
