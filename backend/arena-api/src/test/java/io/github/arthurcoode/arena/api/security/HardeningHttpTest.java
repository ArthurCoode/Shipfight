package io.github.arthurcoode.arena.api.security;

import io.github.arthurcoode.arena.api.ApiTestSupport;
import io.github.arthurcoode.arena.api.events.MatchEventBus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestPropertySource;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Etapa 7 por HTTP real, com os limites LIGADOS e a porta de gestão separada, como em produção. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "arena.rate-limit.enabled=true") // o da classe base desliga
@AutoConfigureObservability
@ExtendWith(OutputCaptureExtension.class)
@Timeout(value = 60, unit = TimeUnit.SECONDS)
class HardeningHttpTest extends ApiTestSupport {

    @LocalServerPort
    int port;

    @LocalManagementPort
    int managementPort;

    @Autowired
    MatchEventBus bus;

    private final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    private final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).build();

    private HttpResponse<String> get(String path) throws Exception {
        return get(port, path);
    }

    private HttpResponse<String> get(int onPort, String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + onPort + path))
                .GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        String token = cookies.getCookieStore().getCookies().stream().filter(c -> c.getName().equals("XSRF-TOKEN"))
                .map(HttpCookie::getValue).findFirst().orElseThrow();
        return http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Content-Type", "application/json").header("X-XSRF-TOKEN", token)
                .header("X-Forwarded-For", "203.0.113." + (System.nanoTime() % 250)) // forjado: deve ser ignorado
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private String register() throws Exception {
        clock.advance(Duration.ofHours(1)); // cotas cheias, seja qual for a ordem dos testes
        get("/api/auth/csrf");
        String email = "h-" + UUID.randomUUID() + "@arena.dev";
        assertThat(post("/api/auth/register", "{\"email\":\"" + email
                + "\",\"displayName\":\"H\",\"password\":\"senha-forte-123\"}").statusCode()).isEqualTo(201);
        return email;
    }

    private HttpResponse<String> login(String email, String password) throws Exception {
        return post("/api/auth/login", "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
    }

    @Test
    void trintaRequisicoesPorMinutoPorUsuario() throws Exception {
        assertThat(login(register(), "senha-forte-123").statusCode()).isEqualTo(200);
        for (int i = 0; i < 30; i++) {
            assertThat(get("/api/me").statusCode()).as("requisição %d", i + 1).isEqualTo(200);
        }
        HttpResponse<String> blocked = get("/api/me");
        assertThat(blocked.statusCode()).isEqualTo(429);
        assertThat(blocked.body()).contains("RATE_LIMITED");
        assertThat(blocked.headers().firstValue("Retry-After")).contains("2");
        assertThat(get("/api/me;x=1").statusCode()).as("variação da URL não escapa").isNotEqualTo(200);
        clock.advance(Duration.ofSeconds(2));
        assertThat(get("/api/me").statusCode()).isEqualTo(200);
    }

    @Test
    void forcaBrutaNoLoginEBarradaMesmoComIpForjado(CapturedOutput output) throws Exception {
        String email = register();
        for (int i = 0; i < 5; i++) {
            assertThat(login(email, "chute-" + i + "-errado").statusCode()).isEqualTo(401);
        }
        HttpResponse<String> blocked = login(email, "senha-forte-123");
        assertThat(blocked.statusCode()).as("nem a senha certa passa durante o bloqueio").isEqualTo(429);
        assertThat(blocked.headers().firstValue("Retry-After")).isPresent();

        assertThat(output).contains("event=login_failed").contains("event=register");
        assertThat(output.toString().lines().filter(l -> l.contains("event=")).toList())
                .as("auditoria sem dado pessoal nem senha").noneMatch(l -> l.contains(email) || l.contains("chute"));
    }

    @Test
    void headersDeSeguranca() throws Exception {
        var headers = get("/api/kits").headers();
        assertThat(headers.firstValue("Content-Security-Policy")).contains("default-src 'none'; frame-ancestors 'none'");
        assertThat(headers.firstValue("X-Content-Type-Options")).contains("nosniff");
        assertThat(headers.firstValue("X-Frame-Options")).contains("DENY");
        assertThat(headers.firstValue("Referrer-Policy")).contains("no-referrer");
        assertThat(headers.firstValue("Permissions-Policy")).isPresent();
    }

    @Test
    void metricasSoNaPortaDeGestao() throws Exception {
        assertThat(get("/actuator/prometheus").statusCode()).isNotEqualTo(200);
        assertThat(get("/actuator/health").statusCode()).isNotEqualTo(200);
        assertThat(get(managementPort, "/actuator/prometheus").body())
                .contains("arena_queue_pending", "arena_rounds_evaluation_timeout_total");
        assertThat(get(managementPort, "/api/kits").statusCode()).as("a API não existe na porta de gestão").isNotEqualTo(200);
    }

    @Test
    void logoutEncerraOSseELimiteDeAbas() throws Exception {
        login(register(), "senha-forte-123");
        String created = post("/api/matches", "{\"kitId\":\"api-tarefas\",\"tier\":\"JUNIOR\",\"mode\":\"SOLO_GHOST\"}").body();
        UUID match = UUID.fromString(created.replaceAll(".*\"matchId\":\"([^\"]+)\".*", "$1"));
        CompletableFuture<Void> ended = http.sendAsync(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/matches/" + match + "/events")).build(),
                HttpResponse.BodyHandlers.ofLines()).thenAccept(r -> r.body().forEach(line -> { }));
        for (int i = 0; i < 100 && bus.connections(match) == 0; i++) {
            Thread.sleep(50);
        }
        assertThat(bus.connections(match)).isOne();
        assertThat(post("/api/auth/logout", "").statusCode()).isEqualTo(204);
        ended.get(10, TimeUnit.SECONDS); // o servidor fechou o stream
        assertThat(bus.connections(match)).isZero();
    }

    @Test
    void dezStreamsPorUsuario() {
        UUID match = UUID.randomUUID();
        for (int i = 0; i < 10; i++) {
            bus.subscribe(match, -1);
        }
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> bus.subscribe(match, -1)).hasMessageContaining("abas");
        bus.subscribe(match, -2); // outro usuário não é afetado
    }
}
