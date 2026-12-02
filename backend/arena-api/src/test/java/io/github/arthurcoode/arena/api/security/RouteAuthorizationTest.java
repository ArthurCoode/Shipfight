package io.github.arthurcoode.arena.api.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.arthurcoode.arena.api.ApiTestSupport;
import io.github.arthurcoode.arena.api.auth.ArenaUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Autorização de TODAS as rotas (Etapa 7). As rotas são lidas do próprio Spring: um endpoint novo
 * que ninguém classificou aqui reprova o teste, em vez de nascer sem revisão.
 */
class RouteAuthorizationTest extends ApiTestSupport {

    private enum Access {
        /** Sem login. */
        PUBLIC,
        /** Com login; a resposta só depende do próprio usuário. */
        LOGGED_IN,
        /** Só jogadores da partida; para os outros ela não existe (404). */
        PLAYER
    }

    private static final Map<String, Access> ROUTES = new TreeMap<>(Map.ofEntries(
            Map.entry("POST /api/auth/register", Access.PUBLIC),
            Map.entry("POST /api/auth/login", Access.PUBLIC),
            Map.entry("GET /api/auth/csrf", Access.PUBLIC),
            Map.entry("GET /api/auth/config", Access.PUBLIC),
            Map.entry("POST /api/auth/password-reset", Access.PUBLIC),
            Map.entry("POST /api/me/password", Access.LOGGED_IN),
            Map.entry("DELETE /api/me", Access.LOGGED_IN),
            Map.entry("POST /api/reports", Access.LOGGED_IN),
            Map.entry("POST /api/matches/{id}/rounds/{round}/finish", Access.PLAYER),
            Map.entry("POST /api/matches/{matchId}/repo-check", Access.PLAYER),
            Map.entry("POST /api/matches/{matchId}/rounds/{round}/submissions/repo", Access.PLAYER),
            Map.entry("POST /api/matches/{matchId}/rounds/{round}/practice/repo", Access.PLAYER),
            Map.entry("GET /api/matches/{matchId}/rounds/{round}/practice", Access.PLAYER),
            Map.entry("POST /api/matches/{matchId}/rounds/{round}/practice", Access.PLAYER),
            Map.entry("GET /api/kits", Access.PUBLIC),
            Map.entry("GET /api/kits/daily", Access.PUBLIC),
            Map.entry("GET /api/kits/{kitId}/starter.zip", Access.PUBLIC),
            Map.entry("GET /api/me", Access.LOGGED_IN),
            Map.entry("GET /api/me/ratings", Access.LOGGED_IN),
            Map.entry("GET /api/matches", Access.LOGGED_IN),
            Map.entry("POST /api/matches", Access.LOGGED_IN),
            Map.entry("GET /api/duels/{code}", Access.LOGGED_IN),
            Map.entry("POST /api/duels/{code}/join", Access.LOGGED_IN),
            Map.entry("GET /api/matches/{id}", Access.PLAYER),
            Map.entry("POST /api/matches/{id}/start", Access.PLAYER),
            Map.entry("POST /api/matches/{id}/abandon", Access.PLAYER),
            Map.entry("GET /api/matches/{id}/result", Access.PLAYER),
            Map.entry("GET /api/matches/{id}/events", Access.PLAYER),
            Map.entry("GET /api/matches/{id}/rounds/{round}/spec", Access.PLAYER),
            Map.entry("GET /api/matches/{id}/rounds/{round}/public-tests", Access.PLAYER),
            Map.entry("GET /api/matches/{matchId}/rounds/{round}/submissions", Access.PLAYER),
            Map.entry("POST /api/matches/{matchId}/rounds/{round}/submissions", Access.PLAYER)));

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping mapping;

    private ArenaUser owner;
    private UUID match;

    @BeforeEach
    void startedMatch() throws Exception {
        owner = newUser();
        match = UUID.fromString(new ObjectMapper().readTree(mvc.perform(post("/api/matches").with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"kitId\":\"api-tarefas\",\"tier\":\"JUNIOR\",\"mode\":\"SOLO_GHOST\"}"))
                .andReturn().getResponse().getContentAsString()).get("matchId").asText());
        mvc.perform(post("/api/matches/{id}/start", match).with(user(owner)).with(csrf()));
    }

    private MockHttpServletRequestBuilder request(String route) {
        String[] parts = route.split(" ");
        String path = parts[1].replace("{id}", match.toString()).replace("{matchId}", match.toString())
                .replace("{round}", "1").replace("{kitId}", "api-tarefas").replace("{code}", "inexistente");
        if (route.startsWith("POST") && (route.endsWith("/submissions") || route.endsWith("/practice"))) {
            return multipart(path).file(new MockMultipartFile("file", "s.zip", "application/zip", new byte[] {1}));
        }
        MockHttpServletRequestBuilder builder = MockMvcRequestBuilders.request(HttpMethod.valueOf(parts[0]), path);
        // Repositório: um link inválido, para o dono receber 422 sem o teste sair para a internet.
        String body = route.endsWith("/repo") || route.endsWith("/repo-check") ? "{\"url\":\"x\"}" : "{}";
        return parts[0].equals("POST") ? builder.contentType(MediaType.APPLICATION_JSON).content(body) : builder;
    }

    private int status(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request).andReturn().getResponse().getStatus();
    }

    @Test
    void todaRotaEstaClassificada() {
        Set<String> actual = new TreeSet<>();
        mapping.getHandlerMethods().keySet().forEach(info -> info.getPatternValues().stream()
                .filter(path -> !path.startsWith("/error"))
                .forEach(path -> info.getMethodsCondition().getMethods().forEach(m -> actual.add(m + " " + path))));
        assertThat(actual).containsExactlyElementsOf(ROUTES.keySet());
    }

    @Test
    void semLoginSoAsPublicas() throws Exception {
        for (Map.Entry<String, Access> route : ROUTES.entrySet()) {
            int status = status(request(route.getKey()).with(csrf()));
            if (route.getValue() == Access.PUBLIC) {
                assertThat(status).as(route.getKey()).isNotIn(401, 403, 404);
            } else {
                assertThat(status).as(route.getKey()).isEqualTo(401);
            }
        }
    }

    @Test
    void partidaDeOutroNaoExisteParaOIntruso() throws Exception {
        ArenaUser intruder = newUser();
        for (Map.Entry<String, Access> route : ROUTES.entrySet()) {
            if (route.getValue() == Access.PLAYER) {
                assertThat(status(request(route.getKey()).with(user(intruder)).with(csrf())))
                        .as("intruso em " + route.getKey()).isEqualTo(404);
            }
        }
        // O dono não recebe 404 em nenhuma: prova que o 404 acima veio da autorização. O "abandon"
        // fica de fora porque mudaria o estado das outras.
        for (Map.Entry<String, Access> route : ROUTES.entrySet()) {
            if (route.getValue() == Access.PLAYER && !route.getKey().endsWith("/abandon")) {
                assertThat(status(request(route.getKey()).with(user(owner)).with(csrf())))
                        .as("dono em " + route.getKey()).isNotEqualTo(404);
            }
        }
    }

    @Test
    void todoPostExigeCsrf() throws Exception {
        for (String route : ROUTES.keySet()) {
            if (route.startsWith("POST")) {
                assertThat(status(request(route).with(user(owner)))).as(route).isEqualTo(403);
            }
        }
    }
}
