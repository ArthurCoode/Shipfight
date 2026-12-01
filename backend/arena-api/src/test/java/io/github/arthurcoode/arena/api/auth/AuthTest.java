package io.github.arthurcoode.arena.api.auth;

import io.github.arthurcoode.arena.api.ApiTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Seção 14.1: sessão com cookie e CSRF. */
class AuthTest extends ApiTestSupport {

    private static String json(String email, String password) {
        return "{\"email\":\"" + email + "\",\"displayName\":\"Ana\",\"password\":\"" + password + "\"}";
    }

    @Test
    void cadastroLoginMeLogout() throws Exception {
        String email = "ana-" + UUID.randomUUID() + "@arena.dev";
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(json(email, "senha-forte-123")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.password").doesNotExist());

        MvcResult login = mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(json(email.toUpperCase(), "senha-forte-123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Ana"))
                .andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        assertThat(session).isNotNull();

        mvc.perform(get("/api/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));

        mvc.perform(post("/api/auth/logout").session(session).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void senhaErradaEEmailInexistenteDaoAMesmaResposta() throws Exception {
        String email = "bia-" + UUID.randomUUID() + "@arena.dev";
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json(email, "senha-forte-123"))).andExpect(status().isCreated());

        for (String attempt : new String[] {json(email, "errada-123"), json("ninguem@arena.dev", "errada-123")}) {
            mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(attempt))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        }
    }

    @Test
    void emailRepetidoESenhaCurtaSaoRecusados() throws Exception {
        String email = "caio-" + UUID.randomUUID() + "@arena.dev";
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json(email, "senha-forte-123"))).andExpect(status().isCreated());
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(json(email, "senha-forte-123")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(json("outro-" + email, "curta")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void postSemTokenCsrfEBarrado() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json("x-" + UUID.randomUUID() + "@arena.dev", "senha-forte-123")))
                .andExpect(status().isForbidden());
    }

    @Test
    void semSessaoRespondeUnauthorizedSemRedirecionar() throws Exception {
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/matches/" + UUID.randomUUID())).andExpect(status().isUnauthorized());
    }

    /** O limite do BCrypt é em BYTES: 40 letras "é" são 40 caracteres e 80 bytes. */
    @Test
    void senhaAcimaDe72BytesERecusadaSemErro500() throws Exception {
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(json("b-" + UUID.randomUUID() + "@arena.dev", "é".repeat(40))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }
}
