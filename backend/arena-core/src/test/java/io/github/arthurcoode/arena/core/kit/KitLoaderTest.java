package io.github.arthurcoode.arena.core.kit;

import io.github.arthurcoode.arena.core.TestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KitLoaderTest {

    @TempDir
    Path dir;

    @Test
    void carregaOKitReal() {
        Kit kit = TestSupport.kit();

        assertThat(kit.id()).isEqualTo("api-tarefas");
        assertThat(kit.version()).isEqualTo("1.0.0");
        assertThat(kit.entrypoint()).containsExactly("python", "-u", "main.py");
        assertThat(kit.limits().caseTimeoutMs()).isEqualTo(2000);
        assertThat(kit.limits().cpus()).isEqualByComparingTo("0.5");
        assertThat(kit.limits().allowedExtensions()).containsExactly(".py", ".md", ".txt");
        assertThat(kit.rounds()).extracting(KitRound::number).containsExactly(1, 2, 3);
        assertThat(kit.round(3).weight()).isEqualByComparingTo("1.5");
        assertThat(kit.round(3).durationSeconds()).isEqualTo(1200);
        assertThat(kit.maxScore()).isEqualByComparingTo("350.00");
    }

    @Test
    void pesoELidoComoDecimalExato() {
        // 1.1 em double é 1.100000000000000088817841970012523...; aqui precisa ser exatamente 1.1.
        assertThat(load(kitYaml("1.1")).round(1).weight()).isEqualTo(new BigDecimal("1.1"));
    }

    @Test
    void hiddenCasesUpToECumulativo() {
        Kit kit = TestSupport.kit();
        assertThat(kit.hiddenCasesUpTo(1)).hasSize(6);
        assertThat(kit.hiddenCasesUpTo(2)).hasSize(14);
        assertThat(kit.hiddenCasesUpTo(3)).hasSize(26);
        assertThatThrownBy(() -> kit.hiddenCasesUpTo(4)).hasMessageContaining("não tem rodada 4");
    }

    @Test
    void listaOsCamposAusentes() throws Exception {
        Files.writeString(dir.resolve("kit.yaml"), "id: x\nversion: 1.0.0\n");
        assertThatThrownBy(() -> KitLoader.load(dir))
                .isInstanceOf(KitException.class)
                .hasMessageContaining("title")
                .hasMessageContaining("rounds");
    }

    @Test
    void exigeRodadasNumeradasEmOrdem() {
        String yaml = kitYaml("1.0").replace("number: 1", "number: 2");
        assertThatThrownBy(() -> load(yaml)).hasMessageContaining("numeradas 1..N");
    }

    @Test
    void exigePesoPositivo() {
        assertThatThrownBy(() -> load(kitYaml("0"))).hasMessageContaining("'weight' precisa ser um número positivo");
    }

    @Test
    void kitSoECompetitivoQuandoDeclarado() {
        assertThat(TestSupport.kit().ranked()).as("o api-tarefas é público: treino").isFalse();
        assertThat(load(kitYaml("1.0")).ranked()).as("padrão").isFalse();
        assertThat(load(kitYaml("1.0") + "\nranked: true\n").ranked()).isTrue();
        assertThatThrownBy(() -> load(kitYaml("1.0") + "\nranked: \"sim\"\n"))
                .hasMessageContaining("'ranked' precisa ser true ou false");
    }

    @Test
    void semKitYaml() {
        assertThatThrownBy(() -> KitLoader.load(dir)).hasMessageContaining("kit.yaml não encontrado");
    }

    private Kit load(String yaml) {
        try {
            Files.writeString(dir.resolve("kit.yaml"), yaml);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return KitLoader.load(dir);
    }

    private static String kitYaml(String weight) {
        return String.join("\n", List.of(
                "id: teste",
                "version: 0.0.1",
                "title: Teste",
                "language: python",
                "runtime_image: img",
                "entrypoint: [python, -u, main.py]",
                "limits:",
                "  total_timeout_ms: 1000",
                "  case_timeout_ms: 100",
                "  memory_mb: 64",
                "  cpus: 0.5",
                "  pids: 8",
                "  max_output_bytes: 1024",
                "  max_submission_bytes: 1024",
                "  max_files: 2",
                "  allowed_extensions: [.py]",
                "rounds:",
                "  - number: 1",
                "    title: R1",
                "    duration_seconds: 60",
                "    weight: " + weight,
                ""));
    }
}
