package io.github.arthurcoode.arena.core.testcase;

import io.github.arthurcoode.arena.core.TestSupport;
import io.github.arthurcoode.arena.core.kit.KitException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TestCaseParserTest {

    @TempDir
    Path dir;

    private Path file(String content) throws Exception {
        Path file = dir.resolve("round-1.jsonl");
        Files.writeString(file, content);
        return file;
    }

    @Test
    void leOsCasosDoKitReal() {
        List<TestCase> cases = TestCaseParser.parse(
                TestSupport.kitDir().resolve("tests/hidden/round-1.jsonl"));
        assertThat(cases).hasSize(6);
        assertThat(cases.getFirst().name()).isEqualTo("r1_rejeita_titulo_vazio");
        assertThat(cases.getFirst().round()).isEqualTo(1);
        assertThat(cases.getFirst().steps()).isNotEmpty();
    }

    @Test
    void ignoraLinhasEmBrancoEFimDeLinhaWindows() throws Exception {
        String line = "{\"name\":\"a\",\"round\":1,\"steps\":[{\"send\":{\"op\":\"x\"},\"expect\":{\"ok\":true}}]}";
        assertThat(TestCaseParser.parse(file(line + "\r\n\r\n" + line.replace("\"a\"", "\"b\"") + "\r\n")))
                .extracting(TestCase::name)
                .containsExactly("a", "b");
    }

    @Test
    void rejeitaIdNoSend() throws Exception {
        Path file = file("{\"name\":\"a\",\"round\":1,\"steps\":[{\"send\":{\"id\":1,\"op\":\"x\"},\"expect\":{}}]}\n");
        assertThatThrownBy(() -> TestCaseParser.parse(file))
                .isInstanceOf(KitException.class)
                .hasMessageContaining("round-1.jsonl:1")
                .hasMessageContaining("o harness numera as mensagens");
    }

    @Test
    void rejeitaResetNoArquivo() throws Exception {
        Path file = file("{\"name\":\"a\",\"round\":1,\"steps\":[{\"send\":{\"op\":\"reset\"},\"expect\":{}}]}\n");
        assertThatThrownBy(() -> TestCaseParser.parse(file)).hasMessageContaining("o harness já faz isso");
    }

    @Test
    void informaALinhaDoJsonInvalido() throws Exception {
        String ok = "{\"name\":\"a\",\"round\":1,\"steps\":[{\"send\":{\"op\":\"x\"},\"expect\":{}}]}";
        Path file = file(ok + "\n{quebrado\n");
        assertThatThrownBy(() -> TestCaseParser.parse(file)).hasMessageContaining("round-1.jsonl:2: JSON inválido");
    }

    @Test
    void rejeitaRoundNaoInteiroEStepsVazio() throws Exception {
        assertThatThrownBy(() -> TestCaseParser.parse(file("{\"name\":\"a\",\"round\":1.5,\"steps\":[]}")))
                .hasMessageContaining("'round' precisa ser inteiro");
        assertThatThrownBy(() -> TestCaseParser.parse(file("{\"name\":\"a\",\"round\":1,\"steps\":[]}")))
                .hasMessageContaining("'steps' precisa ser uma lista não vazia");
    }
}
