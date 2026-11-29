package io.github.arthurcoode.arena.core.kit;

import io.github.arthurcoode.arena.core.TestSupport;
import io.github.arthurcoode.arena.core.harness.Harness;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class KitValidatorTest {

    private final KitValidator validator = new KitValidator(TestSupport::launcher, new Harness());

    @TempDir
    Path temp;

    @BeforeEach
    void requirePython() {
        TestSupport.assumePython();
    }

    @Test
    void kitRealEValido() {
        KitValidator.Report report = validator.validate(TestSupport.kit());

        assertThat(report.problems()).isEmpty();
        assertThat(report.valid()).isTrue();
        assertThat(report.referencePassed()).isEqualTo(26);
        assertThat(report.hiddenTotal()).isEqualTo(26);
        assertThat(report.starterScore()).isEqualByComparingTo("0.00");
        assertThat(report.maxScore()).isEqualByComparingTo("350.00");
        assertThat(report.casesPerRound()).containsEntry(1, "2 públicos, 6 ocultos");
    }

    @Test
    void detectaReferenceQueFalha() throws Exception {
        Path kitDir = copyOfRealKit();
        // Troca a reference pelo starter: deixa de passar nos ocultos.
        Files.copy(kitDir.resolve("starter/main.py"), kitDir.resolve("reference/main.py"),
                StandardCopyOption.REPLACE_EXISTING);
        Files.copy(kitDir.resolve("starter/tasks.py"), kitDir.resolve("reference/tasks.py"));

        KitValidator.Report report = validator.validate(KitLoader.load(kitDir));

        assertThat(report.valid()).isFalse();
        assertThat(report.problems()).anyMatch(problem -> problem.startsWith("reference falha em r1_"));
    }

    @Test
    void detectaCasoQuePassaNoStarterENomeRepetido() throws Exception {
        Path kitDir = copyOfRealKit();
        Path hidden = kitDir.resolve("tests/hidden/round-1.jsonl");
        // Caso "positivo": cria e lista. Passa no starter, logo não mede nada da rodada 1.
        String positive = "{\"name\": \"pub_r1_cria_e_lista\", \"round\": 1, \"steps\": ["
                + "{\"send\": {\"op\": \"create_task\", \"args\": {\"title\": \"a\"}}, \"expect\": {\"ok\": true}}]}\n";
        Files.writeString(hidden, Files.readString(hidden) + positive);

        KitValidator.Report report = validator.validate(KitLoader.load(kitDir));

        assertThat(report.problems())
                .contains("caso novo da rodada 1 passa no starter: pub_r1_cria_e_lista")
                .contains("nome de caso repetido: pub_r1_cria_e_lista");
    }

    private Path copyOfRealKit() {
        Path source = TestSupport.kitDir();
        Path target = temp.resolve("kit");
        try (Stream<Path> walk = Files.walk(source)) {
            walk.filter(path -> !path.toString().contains("__pycache__")).forEach(path -> {
                try {
                    Path destination = target.resolve(source.relativize(path).toString());
                    if (Files.isDirectory(path)) {
                        Files.createDirectories(destination);
                    } else {
                        Files.copy(path, destination);
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return target;
    }
}
