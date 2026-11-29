package io.github.arthurcoode.arena.core.evaluation;

import io.github.arthurcoode.arena.core.TestSupport;
import io.github.arthurcoode.arena.core.evaluation.SubmissionEvaluator.RoundEvaluation;
import io.github.arthurcoode.arena.core.harness.Harness;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.scoring.RoundScore;
import io.github.arthurcoode.arena.core.scoring.ScoreCalculator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Critérios de aceite da Etapa 1, contra o kit real. */
class KitEvaluationTest {

    private final SubmissionEvaluator evaluator = new SubmissionEvaluator();
    private Kit kit;

    @TempDir
    Path temp;

    @BeforeEach
    void setUp() {
        TestSupport.assumePython();
        kit = TestSupport.kit();
    }

    private BigDecimal matchScore(Path round1, Path round2, Path round3) {
        List<RoundScore> rounds = new ArrayList<>();
        Path[] programs = {round1, round2, round3};
        for (int n = 1; n <= 3; n++) {
            rounds.add(evaluator.evaluate(kit, n, TestSupport.launcher(programs[n - 1])).score());
        }
        return ScoreCalculator.finalScore(rounds);
    }

    @Test
    void referenceFaz350() {
        Path reference = kit.referenceDir();
        assertThat(matchScore(reference, reference, reference)).isEqualTo(new BigDecimal("350.00"));
    }

    @Test
    void starterFazZero() {
        Path starter = kit.starterDir();
        assertThat(matchScore(starter, starter, starter)).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    void soARodada1ResolvidaFaz19038ComoNoPython() throws Exception {
        Path round1 = round1OnlySolution();
        assertThat(matchScore(round1, round1, round1)).isEqualTo(new BigDecimal("190.38"));
    }

    @Test
    void mesmaSubmissao5VezesGeraResultadoIdentico() {
        List<RoundEvaluation> runs = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            runs.add(evaluator.evaluate(kit, 3, TestSupport.launcher(kit.referenceDir())));
        }
        RoundEvaluation first = runs.getFirst();
        assertThat(runs).allSatisfy(run -> {
            assertThat(run.score()).isEqualTo(first.score());
            assertThat(run.result().signature()).isEqualTo(first.result().signature());
            assertThat(run.hiddenTestsHash()).isEqualTo(first.hiddenTestsHash());
        });
    }

    @Test
    void registraOsDadosDeReprodutibilidade() {
        RoundEvaluation evaluation = evaluator.evaluate(kit, 1, TestSupport.launcher(kit.referenceDir()));
        assertThat(evaluation.kitVersion()).isEqualTo("1.0.0");
        assertThat(evaluation.harnessVersion()).isEqualTo(Harness.VERSION);
        assertThat(evaluation.hiddenTestsHash()).hasSize(64);
        assertThat(evaluation.runtime()).contains("sem sandbox");
    }

    /** O starter com só a validação da rodada 1 (mesma solução usada no teste do Python). */
    private Path round1OnlySolution() throws Exception {
        Path dir = temp.resolve("round1");
        Files.createDirectories(dir);
        Files.copy(kit.starterDir().resolve("main.py"), dir.resolve("main.py"));
        String tasks = Files.readString(kit.starterDir().resolve("tasks.py"));
        String patched = tasks.replace("    global _next_id\n",
                "    global _next_id\n"
                        + "    if not isinstance(title, str) or not title.strip():\n"
                        + "        raise BusinessError(\"TITLE_REQUIRED\")\n");
        assertThat(patched).isNotEqualTo(tasks);
        Files.writeString(dir.resolve("tasks.py"), patched);
        return dir;
    }
}
