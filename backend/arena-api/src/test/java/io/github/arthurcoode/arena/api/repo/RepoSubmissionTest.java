package io.github.arthurcoode.arena.api.repo;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.arthurcoode.arena.api.ApiTestSupport;
import io.github.arthurcoode.arena.api.auth.ArenaUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import java.io.ByteArrayOutputStream;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Envio por repositório, com o GitHub substituído por um dublê (ADR 0032). */
class RepoSubmissionTest extends ApiTestSupport {

    private static final String COMMIT = "0cbfff8f96000e3903ed4b3c375c90822e506be0";

    @MockitoBean
    RepoFetcher fetcher;

    private final ObjectMapper json = new ObjectMapper();
    private ArenaUser player;
    private UUID match;

    @BeforeEach
    void setUp() throws Exception {
        player = newUser();
        match = UUID.fromString(json.readTree(mvc.perform(post("/api/matches").with(user(player)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"kitId\":\"api-tarefas\",\"tier\":\"JUNIOR\",\"mode\":\"SOLO_GHOST\"}"))
                .andReturn().getResponse().getContentAsString()).get("matchId").asText());
    }

    private static byte[] archive(String... names) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (String name : names) {
                out.putNextEntry(new ZipEntry("shipfight-tarefas-" + COMMIT + "/" + name));
                out.write("print('oi')".getBytes());
                out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private ResultActions send(String path, String url) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path, match)
                .with(user(player)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"url\":\"" + url + "\"}"));
    }

    @Test
    void verificaORepositorioAntesDaPartida() throws Exception {
        when(fetcher.fetch(any())).thenReturn(new RepoFetcher.Archive(archive("main.py", "tasks.py", "README.md"), COMMIT));
        send("/api/matches/{id}/repo-check", "github.com/ana/shipfight-tarefas").andExpect(status().isOk())
                .andExpect(jsonPath("$.repo").value("https://github.com/ana/shipfight-tarefas"))
                .andExpect(jsonPath("$.commit").value(COMMIT))
                .andExpect(jsonPath("$.files").value(2)).andExpect(jsonPath("$.skipped").value(1));
    }

    @Test
    void enviaOCommitAtualERegistraDeOndeVeio() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/matches/{id}/start", match)
                .with(user(player)).with(csrf())).andExpect(status().isOk());
        when(fetcher.fetch(any())).thenReturn(new RepoFetcher.Archive(archive("main.py"), COMMIT));

        send("/api/matches/{id}/rounds/1/submissions/repo", "https://github.com/ana/shipfight-tarefas")
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.commit").value(COMMIT));
        send("/api/matches/{id}/rounds/1/practice/repo", "https://github.com/ana/shipfight-tarefas").andExpect(status().isAccepted());

        assertThat(jdbc.queryForList("SELECT status || ' ' || source_repo || ' ' || source_commit FROM submissions WHERE match_id = ? ORDER BY id",
                String.class, match)).containsExactly(
                "ACCEPTED https://github.com/ana/shipfight-tarefas " + COMMIT,
                "PRACTICE https://github.com/ana/shipfight-tarefas " + COMMIT);
        mvc.perform(get("/api/matches/{id}/rounds/1/submissions", match).with(user(player)))
                .andExpect(jsonPath("$[0].commit").value(COMMIT));
    }

    @Test
    void erroDoRepositorioChegaComCodigoEOLinkRuimNemSaiParaARede() throws Exception {
        send("/api/matches/{id}/repo-check", "https://169.254.169.254/latest/meta-data")
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("INVALID_REPO_URL"));
        verify(fetcher, never()).fetch(any());

        when(fetcher.fetch(any())).thenThrow(new RepoFetcher.RepoException("REPO_NOT_FOUND", "não encontrado"));
        send("/api/matches/{id}/repo-check", "github.com/ana/privado")
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("REPO_NOT_FOUND"));
    }

    @Test
    void repositorioSemOArquivoPrincipalNaoViraEnvio() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/matches/{id}/start", match)
                .with(user(player)).with(csrf()));
        when(fetcher.fetch(any())).thenReturn(new RepoFetcher.Archive(archive("src/main.py"), COMMIT));
        send("/api/matches/{id}/rounds/1/submissions/repo", "github.com/ana/x")
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("REPO_MISSING_MAIN"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM submissions WHERE match_id = ?", Integer.class, match)).isZero();
    }
}
