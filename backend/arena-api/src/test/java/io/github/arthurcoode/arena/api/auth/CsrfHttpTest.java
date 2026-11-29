package io.github.arthurcoode.arena.api.auth;

import io.github.arthurcoode.arena.api.ApiTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * O fluxo de CSRF como um navegador faz, por HTTP DE VERDADE (servidor em porta aleatória e
 * cliente que guarda cookies).
 *
 * <p>Por que não MockMvc aqui: o {@code with(csrf())} do spring-security-test troca, de forma
 * permanente, o repositório de CSRF do filtro (no contexto compartilhado entre as classes de
 * teste) por um que não emite cookie. O resultado dependeria da ordem das classes, e no CI
 * dependeu. Com um servidor próprio e sem {@code csrf()}, este teste vê o comportamento real.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CsrfHttpTest extends ApiTestSupport {

    @LocalServerPort
    int port;

    private final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    private final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).build();

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private HttpCookie cookie(String name) {
        return cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> cookie.getName().equals(name))
                .findFirst()
                .orElse(null);
    }

    private HttpRequest.Builder postJson(String path, String json) {
        return HttpRequest.newBuilder(uri(path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json));
    }

    @Test
    void spaRecebeOCookieXsrfEUsaONoHeaderParaCadastrarELogar() throws Exception {
        HttpResponse<String> csrf = send(HttpRequest.newBuilder(uri("/api/auth/csrf")).GET());
        assertThat(csrf.statusCode()).isEqualTo(200);
        HttpCookie xsrf = cookie("XSRF-TOKEN");
        assertThat(xsrf).as("cookie XSRF-TOKEN emitido").isNotNull();
        assertThat(xsrf.isHttpOnly()).as("o JavaScript precisa ler o cookie").isFalse();

        String email = "spa-" + UUID.randomUUID() + "@arena.dev";
        String register = "{\"email\":\"" + email + "\",\"displayName\":\"Spa\",\"password\":\"senha-forte-123\"}";

        // Sem o header: barrado, mesmo com o cookie (é isso que impede outro site de submeter).
        assertThat(send(postJson("/api/auth/register", register)).statusCode()).isEqualTo(403);

        // Com o valor do cookie no header X-XSRF-TOKEN: aceito.
        assertThat(send(postJson("/api/auth/register", register)
                .header("X-XSRF-TOKEN", cookie("XSRF-TOKEN").getValue())).statusCode()).isEqualTo(201);

        HttpResponse<String> login = send(postJson("/api/auth/login",
                "{\"email\":\"" + email + "\",\"password\":\"senha-forte-123\"}")
                .header("X-XSRF-TOKEN", cookie("XSRF-TOKEN").getValue()));
        assertThat(login.statusCode()).isEqualTo(200);
        HttpCookie session = cookie("JSESSIONID");
        assertThat(session).as("cookie de sessão").isNotNull();
        assertThat(session.isHttpOnly()).as("a sessão NÃO pode ser lida pelo JavaScript").isTrue();

        HttpResponse<String> me = send(HttpRequest.newBuilder(uri("/api/me")).GET());
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(me.body()).contains(email);
    }
}
