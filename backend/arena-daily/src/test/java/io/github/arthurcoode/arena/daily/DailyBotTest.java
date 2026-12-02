package io.github.arthurcoode.arena.daily;

import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.kit.KitLoader;
import io.github.arthurcoode.arena.core.kit.Language;
import io.github.arthurcoode.arena.core.kit.TestKind;
import io.github.arthurcoode.arena.sandbox.DockerClient;
import io.github.arthurcoode.arena.sandbox.SandboxRuntime;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Um dia inteiro de verdade: 15 desafios, 5 linguagens, referência e starter no sandbox. */
class DailyBotTest {

    static final String SECRET = "segredo-so-de-teste-0123456789";
    private static final DockerClient DOCKER = new DockerClient();

    @TempDir
    Path temp;

    private DailyCheck.Prover sandbox() {
        boolean required = "true".equalsIgnoreCase(System.getenv("ARENA_REQUIRE_SANDBOX"));
        boolean ready = DOCKER.available() && Stream.of(Language.values()).allMatch(l -> DOCKER.imageExists(l.image()))
                && (DOCKER.hasRuntime("runsc") || "true".equals(System.getenv(SandboxRuntime.INSECURE_FLAG)));
        assertThat(ready || !required).as("o CI exige o sandbox com as imagens de todas as linguagens").isTrue();
        Assumptions.assumeTrue(ready, "sem Docker, imagens ou runtime");
        SandboxRuntime runtime = SandboxRuntime.detect(DOCKER, System.getenv());
        return new SandboxProver(DOCKER, runtime, temp.resolve("jobs"), "daily-test");
    }

    private static List<Kit> kits(Path day) throws IOException {
        try (Stream<Path> children = Files.list(day)) {
            return children.sorted().map(KitLoader::load).toList();
        }
    }

    @Test
    @Timeout(value = 25, unit = TimeUnit.MINUTES)
    void publicaQuinzeDesafiosProvadosEmTodasAsLinguagens() throws Exception {
        LocalDate day = LocalDate.of(2026, 12, 2);
        Path dir = temp.resolve("daily");
        DailyBot bot = new DailyBot(dir, SECRET, sandbox(), 4, System.out::println);
        assertThat(bot.ensure(day)).isTrue();
        assertThat(bot.ensure(day)).as("rodar de novo não refaz nada").isFalse();

        List<Kit> kits = kits(dir.resolve("2026-12-02"));
        assertThat(kits).hasSize(15).allSatisfy(kit -> {
            assertThat(kit.day()).isEqualTo(day);
            assertThat(kit.languages()).containsExactly(Language.values());
            assertThat(kit.ranked()).isFalse();
        });
        for (String tier : Library.TIERS) {
            assertThat(kits).filteredOn(kit -> kit.tier().equals(tier)).hasSize(DailyBot.PER_TIER)
                    .extracting(Kit::title).doesNotHaveDuplicates();
        }
        assertThat(Files.exists(dir.resolve(".staging-2026-12-02"))).isFalse();
    }

    /** Sem sandbox: a geração em si, com uma prova que aprova tudo. */
    private DailyBot withoutSandbox(Path dir, String secret) {
        return new DailyBot(dir, secret, (kit, language, program, cases, job) -> {
            throw new IllegalStateException("sandbox fora do ar");
        }, 2, message -> { });
    }

    @Test
    void falhaNaProvaNaoPublicaNada() {
        Path dir = temp.resolve("daily");
        assertThatThrownBy(() -> withoutSandbox(dir, SECRET).ensure(LocalDate.of(2026, 12, 2)))
                .hasMessageContaining("não publicados");
        assertThat(Files.exists(dir.resolve("2026-12-02"))).isFalse();
    }

    @Test
    void segredoCurtoERecusado() {
        assertThatThrownBy(() -> withoutSandbox(temp, "curto")).hasMessageContaining("16 caracteres");
    }

    @Test
    void kitGravadoCarregaENaoVazaOsOcultosNoStarter() throws Exception {
        Model model = Library.of("SENIOR").get(0).build(1, new java.util.Random(3));
        CaseGenerator.Suite suite = new CaseGenerator(model, 3).generate();
        new KitWriter(temp.resolve("k")).write("d20261202-senior-1", LocalDate.of(2026, 12, 2), "SENIOR", model, suite);
        Kit kit = KitLoader.load(temp.resolve("k"));
        assertThat(kit.hiddenCasesUpTo(3)).hasSameSizeAs(suite.hidden());
        assertThat(kit.cases(TestKind.PUBLIC, 1)).isNotEmpty();
        assertThat(kit.hints().keySet()).containsExactlyInAnyOrderElementsOf(suite.hidden().stream().map(CaseGenerator.Case::name).toList());
        for (Language language : Language.values()) {
            assertThat(kit.starterDir(language).resolve(language.mainFile())).exists();
            try (Stream<Path> files = Files.list(kit.starterDir(language))) {
                assertThat(files.map(DailyBotTest::read).toList()).noneMatch(t -> t.contains("\"ops\"") || t.contains("r1_"));
            }
        }
        // Toda regra aparece escrita no enunciado da rodada dela.
        for (Model.Rule rule : model.rules()) {
            assertThat(Files.readString(kit.specFile(rule.round()))).contains(rule.text());
        }
        assertThat(Map.of("tier", kit.tier())).containsEntry("tier", "SENIOR");
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
