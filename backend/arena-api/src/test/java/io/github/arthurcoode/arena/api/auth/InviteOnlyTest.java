package io.github.arthurcoode.arena.api.auth;

import io.github.arthurcoode.arena.api.ApiTestSupport;
import io.github.arthurcoode.arena.core.kit.TreeHash;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Beta fechado: cadastro só com convite de uso único (ADR 0031). */
@TestPropertySource(properties = "arena.registration.invite-only=true")
class InviteOnlyTest extends ApiTestSupport {

    private String invite(Duration valid) {
        String code = "convite-" + UUID.randomUUID();
        jdbc.update("INSERT INTO invites (code_hash, expires_at) VALUES (?, ?)",
                TreeHash.sha256(code.getBytes(StandardCharsets.UTF_8)), Timestamp.from(clock.instant().plus(valid)));
        return code;
    }

    private ResultActions register(String code) throws Exception {
        return mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"i-" + UUID.randomUUID() + "@arena.dev\",\"displayName\":\"I\",\"password\":\"senha-forte-123\""
                        + (code == null ? "" : ",\"inviteCode\":\"" + code + "\"") + "}"));
    }

    private int users() {
        return jdbc.queryForObject("SELECT count(*) FROM users", Integer.class);
    }

    @Test
    void semConviteInvalidoOuVencidoNaoCriaConta() throws Exception {
        mvc.perform(get("/api/auth/config")).andExpect(jsonPath("$.inviteOnly").value(true));
        int before = users();
        register(null).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("INVITE_REQUIRED"));
        register("inventado").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("INVALID_INVITE"));
        register(invite(Duration.ofSeconds(-1))).andExpect(status().isForbidden());
        assertThat(users()).as("cadastro recusado é desfeito").isEqualTo(before);
    }

    @Test
    void conviteValeUmaVezSoMesmoComCadastrosSimultaneos() throws Exception {
        String code = invite(Duration.ofDays(7));
        ExecutorService pool = Executors.newFixedThreadPool(4);
        List<Future<Integer>> results = new java.util.ArrayList<>();
        for (int i = 0; i < 4; i++) {
            results.add(pool.submit(() -> register("  " + code + " ").andReturn().getResponse().getStatus()));
        }
        List<Integer> codes = new java.util.ArrayList<>();
        for (Future<Integer> result : results) {
            codes.add(result.get());
        }
        pool.shutdown();
        assertThat(codes).containsExactlyInAnyOrder(201, 403, 403, 403);
        assertThat(jdbc.queryForObject("SELECT used_by IS NOT NULL FROM invites WHERE code_hash = ?", Boolean.class,
                TreeHash.sha256(code.getBytes(StandardCharsets.UTF_8)))).isTrue();
    }
}
