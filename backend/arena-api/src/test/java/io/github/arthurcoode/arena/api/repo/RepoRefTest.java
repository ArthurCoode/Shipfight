package io.github.arthurcoode.arena.api.repo;

import io.github.arthurcoode.arena.core.kit.Language;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RepoRefTest {

    @Test
    void aceitaAsFormasComunsDoLink() {
        for (String link : List.of("https://github.com/ana/shipfight-tarefas", "github.com/ana/shipfight-tarefas",
                "https://github.com/ana/shipfight-tarefas.git", "https://www.github.com/ana/shipfight-tarefas/",
                "  https://github.com/ana/shipfight-tarefas?tab=readme#x  ")) {
            RepoRef ref = RepoRef.parse(link);
            assertThat(ref.host()).as(link).isEqualTo(RepoRef.Host.GITHUB);
            assertThat(ref.url()).as(link).isEqualTo("https://github.com/ana/shipfight-tarefas");
            assertThat(ref.ref()).as(link).isNull();
        }
        assertThat(RepoRef.parse("https://github.com/ana/repo/tree/feature/r2").ref()).isEqualTo("feature/r2");
        RepoRef lab = RepoRef.parse("https://gitlab.com/time/sub/repo/-/tree/dev");
        assertThat(lab.path()).isEqualTo("time/sub/repo");
        assertThat(lab.ref()).isEqualTo("dev");
        assertThat(lab.name()).isEqualTo("repo");
    }

    /** Nenhum destes pode virar um acesso a outro host, outra porta ou outro caminho. */
    @ParameterizedTest
    @ValueSource(strings = {
            "", "http://github.com/a/b", "https://github.com.evil.com/a/b", "https://evil.com/github.com/a/b",
            "https://user:x@github.com/a/b", "https://github.com:8443/a/b", "https://169.254.169.254/a/b",
            "https://localhost/a/b", "https://github.com/a", "https://github.com/a/b/c", "https://github.com/../b",
            "https://github.com/a/%2e%2e", "https://github.com/a/b/tree/../../x", "https://github.com/a/b/tree/-x",
            "file:///etc/passwd", "https://github.com/a/b c", "ssh://git@github.com/a/b",
    })
    void recusaQualquerOutraCoisa(String link) {
        assertThatThrownBy(() -> RepoRef.parse(link)).isInstanceOf(IllegalArgumentException.class);
    }

    private static byte[] zip(String... namesAndContents) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (int i = 0; i < namesAndContents.length; i += 2) {
                out.putNextEntry(new ZipEntry(namesAndContents[i]));
                out.write(namesAndContents[i + 1].getBytes());
                out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static List<String> names(byte[] zip) throws Exception {
        List<String> names = new ArrayList<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) {
                names.add(e.getName());
            }
        }
        return names;
    }

    @Test
    void tiraAPastaDeForaEFicaSoComOCodigo() throws Exception {
        RepoPackager.Packed packed = RepoPackager.pack(zip(
                "repo-abc/main.py", "print(1)", "repo-abc/tasks.py", "x = 1", "repo-abc/README.md", "# oi",
                "repo-abc/.github/workflows/ci.py", "x", "repo-abc/.venv/lib/a.py", "x", "repo-abc/docs/foto.png", "x",
                "repo-abc/pacote/util.py", "y"), Language.PYTHON);
        assertThat(names(packed.zip())).containsExactly("main.py", "tasks.py", "pacote/util.py");
        assertThat(packed.skipped()).isEqualTo(4);
    }

    @Test
    void semOArquivoPrincipalNaRaizExplicaOQueFalta() throws Exception {
        assertThatThrownBy(() -> RepoPackager.pack(zip("repo-abc/src/main.py", "x"), Language.PYTHON))
                .isInstanceOf(RepoFetcher.RepoException.class).hasMessageContaining("main.py na raiz")
                .extracting(e -> ((RepoFetcher.RepoException) e).code()).isEqualTo("REPO_MISSING_MAIN");
        assertThatThrownBy(() -> RepoPackager.pack(zip("repo-abc/README.md", "x"), Language.JAVA))
                .extracting(e -> ((RepoFetcher.RepoException) e).code()).isEqualTo("REPO_NO_CODE");
    }

    @Test
    void arquivoGrandeDemaisParaAntesDeEncherAMemoria() throws Exception {
        String big = "x".repeat(RepoPackager.MAX_FILE_BYTES + 1);
        assertThatThrownBy(() -> RepoPackager.pack(zip("r/main.py", big), Language.PYTHON))
                .extracting(e -> ((RepoFetcher.RepoException) e).code()).isEqualTo("REPO_TOO_LARGE");
    }
}
