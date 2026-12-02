package io.github.arthurcoode.arena.core.evaluation;

import io.github.arthurcoode.arena.core.harness.EvaluationResult;
import io.github.arthurcoode.arena.core.harness.Harness;
import io.github.arthurcoode.arena.core.harness.ProgramLauncher;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.scoring.RoundScore;

/**
 * Avalia uma submissão numa rodada: roda os ocultos de 1..N e calcula os pontos.
 *
 * <p>Esta é a operação que o CLI chama agora e que o worker vai chamar na Etapa 3. Ter um
 * único ponto de entrada garante que os dois pontuam exatamente do mesmo jeito.
 */
public final class SubmissionEvaluator {

    private final Harness harness;

    public SubmissionEvaluator(Harness harness) {
        this.harness = harness;
    }

    public SubmissionEvaluator() {
        this(new Harness());
    }

    /** Resultado de uma avaliação, com os dados de reprodutibilidade da seção 10.4. */
    public record RoundEvaluation(
            RoundScore score,
            EvaluationResult result,
            String kitVersion,
            String hiddenTestsHash,
            String harnessVersion,
            String runtime) {
    }

    /** Testes PÚBLICOS das rodadas 1..N: o que o jogador vê. Não entra no placar. */
    public RoundEvaluation practice(Kit kit, int round, ProgramLauncher launcher) {
        java.util.List<io.github.arthurcoode.arena.core.testcase.TestCase> cases = new java.util.ArrayList<>();
        for (int n = 1; n <= round; n++) {
            cases.addAll(kit.cases(io.github.arthurcoode.arena.core.kit.TestKind.PUBLIC, n));
        }
        EvaluationResult result = harness.run(cases, launcher, kit.limits());
        RoundScore score = new RoundScore(round, kit.round(round).weight(), result.passed(), result.total());
        return new RoundEvaluation(score, result, kit.version(), kit.hiddenTestsHash(), Harness.VERSION, launcher.describe());
    }

    public RoundEvaluation evaluate(Kit kit, int round, ProgramLauncher launcher) {
        EvaluationResult result = harness.run(kit.hiddenCasesUpTo(round), launcher, kit.limits());
        RoundScore score = new RoundScore(round, kit.round(round).weight(), result.passed(), result.total());
        return new RoundEvaluation(score, result, kit.version(), kit.hiddenTestsHash(), Harness.VERSION,
                launcher.describe());
    }
}
