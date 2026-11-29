package io.github.arthurcoode.arena.core.kit;

import io.github.arthurcoode.arena.core.TestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class TreeHashTest {

    /**
     * Valor calculado pelo avaliador Python (tools/arena_local.py validate). Se este teste
     * quebrar sem ninguém ter mexido nos testes ocultos, as duas implementações divergiram.
     * Se os testes ocultos mudaram de propósito, a versão do kit precisa mudar junto.
     */
    private static final String PYTHON_HIDDEN_HASH = "b9a7094f0f9f329b3eb398da3d9fc33a253f719dbf8a84fb84ca2db0b611bb9d";

    @TempDir
    Path dir;

    @Test
    void mesmoHashQueOAvaliadorPython() {
        assertThat(TestSupport.kit().hiddenTestsHash()).isEqualTo(PYTHON_HIDDEN_HASH);
    }

    @Test
    void mudaQuandoOConteudoMuda() throws Exception {
        Files.writeString(dir.resolve("a.jsonl"), "1");
        String before = TreeHash.sha256(dir);
        Files.writeString(dir.resolve("a.jsonl"), "2");
        assertThat(TreeHash.sha256(dir)).isNotEqualTo(before);
    }

    @Test
    void mudaQuandoUmArquivoERenomeado() throws Exception {
        Files.writeString(dir.resolve("a.jsonl"), "1");
        String before = TreeHash.sha256(dir);
        Files.move(dir.resolve("a.jsonl"), dir.resolve("b.jsonl"));
        assertThat(TreeHash.sha256(dir)).isNotEqualTo(before);
    }

    @Test
    void ignoraPycache() throws Exception {
        Files.writeString(dir.resolve("main.py"), "x = 1");
        String before = TreeHash.sha256(dir);
        Files.createDirectories(dir.resolve("__pycache__"));
        Files.writeString(dir.resolve("__pycache__/main.cpython-312.pyc"), "lixo");
        assertThat(TreeHash.sha256(dir)).isEqualTo(before);
    }
}
