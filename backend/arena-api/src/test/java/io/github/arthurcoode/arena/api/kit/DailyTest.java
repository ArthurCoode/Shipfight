package io.github.arthurcoode.arena.api.kit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.arthurcoode.arena.api.ApiTestSupport;
import io.github.arthurcoode.arena.api.auth.ArenaUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Desafios diários e linguagens (ADR 0030). O relógio dos testes começa em 29/11/2026, 15h em São Paulo. */
class DailyTest extends ApiTestSupport {

    private static final Path DIR = temp();

    @Autowired
    DailyCatalog daily;

    private final ObjectMapper json = new ObjectMapper();

    private static Path temp() {
        try {
            return Files.createTempDirectory("arena-daily-test");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void dir(DynamicPropertyRegistry registry) {
        kit("2026-11-28", "d20261128-junior-1", "JUNIOR");
        kit("2026-11-29", "d20261129-junior-1", "JUNIOR");
        kit("2026-11-29", "d20261129-pleno-1", "PLENO");
        kit("2026-11-30", "d20261130-junior-1", "JUNIOR");
        kit(".staging-2026-11-29", "d20261129-junior-9", "JUNIOR"); // ainda não provado
        text("2026-11-29/d20261129-senior-1/kit.yaml", "{lixo");
        registry.add("arena.daily-dir", DIR::toString);
    }

    private static void text(String path, String content) {
        try {
            Files.createDirectories(DIR.resolve(path).getParent());
            Files.writeString(DIR.resolve(path), content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void kit(String day, String id, String tier) {
        String root = day + "/" + id + "/";
        String date = day.replace(".staging-", "");
        text(root + "kit.yaml", """
                {"id":"%s","version":"1.0.0","title":"Desafio %s","summary":"Resumo","day":"%s","tier":"%s","ranked":false,
                 "languages":["python","javascript","java"],
                 "limits":{"total_timeout_ms":40000,"case_timeout_ms":2000,"memory_mb":256,"cpus":0.5,"pids":64,
                   "max_output_bytes":65536,"max_submission_bytes":262144,"max_files":20,"allowed_extensions":[".md"]},
                 "rounds":[{"number":1,"title":"A","duration_seconds":600,"weight":1.0},
                           {"number":2,"title":"B","duration_seconds":600,"weight":1.0},
                           {"number":3,"title":"C","duration_seconds":600,"weight":1.5}]}
                """.formatted(id, id, date, tier));
        for (int r = 1; r <= 3; r++) {
            String line = "{\"name\":\"%s_r" + r + "\",\"round\":" + r + ",\"steps\":[{\"send\":{\"op\":\"x\"},\"expect\":{\"ok\":true}}]}\n";
            text(root + "tests/hidden/round-" + r + ".jsonl", line.formatted("oculto"));
            text(root + "tests/public/round-" + r + ".jsonl", line.formatted("publico"));
            text(root + "spec/round-" + r + ".md", "# Rodada " + r);
        }
        text(root + "starter/python/main.py", "PY");
        text(root + "starter/javascript/main.js", "JS");
        text(root + "starter/java/Main.java", "JAVA");
    }

    private JsonNode read(String path) throws Exception {
        return json.readTree(mvc.perform(get(path)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private List<String> ids() throws Exception {
        List<String> ids = new ArrayList<>();
        read("/api/kits").forEach(k -> ids.add(k.get("id").asText()));
        return ids;
    }

    private ResultActions create(ArenaUser who, String kit, String tier, String language) throws Exception {
        return mvc.perform(post("/api/matches").with(user(who)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"kitId\":\"" + kit + "\",\"tier\":\"" + tier + "\",\"mode\":\"SOLO_GHOST\""
                        + (language == null ? "" : ",\"language\":\"" + language + "\"") + "}"));
    }

    @Test
    void mostraSoODeHojeEOsPermanentes() throws Exception {
        assertThat(ids()).containsExactly("api-tarefas", "d20261129-junior-1", "d20261129-pleno-1");
        JsonNode view = read("/api/kits/daily");
        assertThat(view.get("day").asText()).isEqualTo("2026-11-29");
        assertThat(view.get("renewsAt").asText()).as("meia-noite de São Paulo").isEqualTo("2026-11-30T03:00:00Z");
        JsonNode kit = read("/api/kits").get(1);
        assertThat(kit.get("tier").asText()).isEqualTo("JUNIOR");
        assertThat(kit.get("languages")).extracting(l -> l.get("label").asText()).containsExactly("Python", "JavaScript", "Java");
    }

    @Test
    void viraAMeiaNoiteDeSaoPauloEPartidaDeOntemContinua() throws Exception {
        ArenaUser player = newUser();
        String id = json.readTree(create(player, "d20261129-junior-1", "JUNIOR", "java").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("matchId").asText();
        clock.advance(Duration.ofHours(8).plusMinutes(59));
        assertThat(ids()).contains("d20261129-junior-1");
        clock.advance(Duration.ofMinutes(1));
        assertThat(ids()).containsExactly("api-tarefas", "d20261130-junior-1");

        create(player, "d20261129-junior-1", "JUNIOR", "java").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DAILY_EXPIRED"));
        mvc.perform(post("/api/matches/" + id + "/start").with(user(player)).with(csrf())).andExpect(status().isOk());
        mvc.perform(get("/api/matches/" + id + "/rounds/1/spec").with(user(player))).andExpect(status().isOk());
        mvc.perform(get("/api/kits/d20261129-junior-1/starter.zip?language=java")).andExpect(status().isOk());
    }

    @Test
    void semDesafioDeHojeFicaOUltimo() throws Exception {
        clock.advance(Duration.ofDays(5));
        assertThat(read("/api/kits/daily").get("day").asText()).isEqualTo("2026-11-30");
        assertThat(ids()).contains("d20261130-junior-1");
    }

    @Test
    void oDeAmanhaNaoExisteAntesDaHora() throws Exception {
        mvc.perform(get("/api/kits/d20261130-junior-1/starter.zip")).andExpect(status().isNotFound());
        create(newUser(), "d20261130-junior-1", "JUNIOR", null).andExpect(status().isNotFound());
        create(newUser(), "d20261129-junior-9", "JUNIOR", null).andExpect(status().isNotFound()); // em preparo
    }

    @Test
    void faixaELinguagemSaoDoDesafio() throws Exception {
        create(newUser(), "d20261129-junior-1", "SENIOR", null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TIER_MISMATCH"));
        create(newUser(), "d20261129-junior-1", "JUNIOR", "php").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LANGUAGE_NOT_AVAILABLE"));
        mvc.perform(get("/api/kits/d20261129-junior-1/starter.zip?language=php")).andExpect(status().isNotFound());
        String js = new String(mvc.perform(get("/api/kits/d20261129-junior-1/starter.zip?language=javascript"))
                .andReturn().getResponse().getContentAsByteArray(), StandardCharsets.ISO_8859_1);
        assertThat(js).contains("main.js").doesNotContain("main.py").doesNotContain("Main.java").doesNotContain(".jsonl");
    }

    @Test
    void oZipEConferidoPelaLinguagemDaPartida() throws Exception {
        ArenaUser player = newUser();
        UUID id = UUID.fromString(json.readTree(create(player, "d20261129-junior-1", "JUNIOR", "java")
                .andReturn().getResponse().getContentAsString()).get("matchId").asText());
        mvc.perform(post("/api/matches/{id}/start", id).with(user(player)).with(csrf()))
                .andExpect(jsonPath("$.language.mainFile").value("Main.java"))
                .andExpect(jsonPath("$.language.label").value("Java"));
        submit(player, id, "main.py").andExpect(status().isUnprocessableEntity());
        submit(player, id, "Main.java").andExpect(status().isAccepted());
        submit(player, id, "Main.java", "extra.py").andExpect(status().isUnprocessableEntity());
        assertThat(jdbc.queryForObject("SELECT language FROM matches WHERE id = ?", String.class, id)).isEqualTo("java");
    }

    private ResultActions submit(ArenaUser player, UUID id, String... files) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (String file : files) {
                out.putNextEntry(new ZipEntry(file));
                out.closeEntry();
            }
        }
        return mvc.perform(multipart("/api/matches/{id}/rounds/1/submissions", id)
                .file(new MockMultipartFile("file", "s.zip", "application/zip", bytes.toByteArray())).with(user(player)).with(csrf()));
    }

    @Test
    void desafioDiarioTemFantasmaSoDaFaixaDele() {
        assertThat(jdbc.queryForList("SELECT g.tier FROM ghost_runs g JOIN kit_versions v ON v.id = g.kit_version_id "
                + "WHERE v.kit_id = 'd20261129-pleno-1'", String.class)).containsExactly("PLENO");
    }

    @Test
    void diaNovoEntraSemReiniciar() throws Exception {
        clock.advance(Duration.ofDays(20)); // um dia só deste teste: o catálogo é compartilhado
        assertThat(ids()).doesNotContain("d20261219-senior-2");
        kit("2026-12-19", "d20261219-senior-2", "SENIOR");
        daily.refresh();
        assertThat(ids()).containsExactly("api-tarefas", "d20261219-senior-2");
    }
}
