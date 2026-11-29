package io.github.arthurcoode.arena.cli;

import io.github.arthurcoode.arena.core.evaluation.SubmissionEvaluator;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.kit.KitLoader;
import io.github.arthurcoode.arena.core.kit.KitRound;
import io.github.arthurcoode.arena.core.scoring.RoundScore;
import io.github.arthurcoode.arena.core.scoring.ScoreCalculator;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;

import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.concurrent.Callable;

/** Pontuação de uma partida inteira: a última submissão válida de cada rodada. */
@Command(name = "score", mixinStandardHelpOptions = true,
        description = "Calcula a pontuação final de uma partida (uma submissão por rodada).")
final class ScoreCommand implements Callable<Integer> {

    @CommandLine.Spec
    CommandLine.Model.CommandSpec spec;

    @Option(names = "--kit", required = true, description = "Pasta do kit.")
    Path kitDir;

    @Option(names = "--round1", description = "Submissão da rodada 1 (pasta).")
    Path round1;

    @Option(names = "--round2", description = "Submissão da rodada 2 (pasta).")
    Path round2;

    @Option(names = "--round3", description = "Submissão da rodada 3 (pasta).")
    Path round3;

    @Mixin
    RuntimeOptions runtime;

    @Override
    public Integer call() {
        runtime.requireTrusted();
        Kit kit = KitLoader.load(kitDir);
        Map<Integer, Path> programs = new HashMap<>();
        if (round1 != null) programs.put(1, round1);
        if (round2 != null) programs.put(2, round2);
        if (round3 != null) programs.put(3, round3);

        SubmissionEvaluator evaluator = new SubmissionEvaluator();
        PrintWriter out = spec.commandLine().getOut();
        List<RoundScore> scores = new ArrayList<>();
        out.println();
        for (KitRound round : kit.rounds()) {
            Path program = programs.get(round.number());
            if (program == null) {
                scores.add(RoundScore.noSubmission(round.number(), round.weight()));
                out.printf("  Rodada %d: sem submissão válida → 0.00%n", round.number());
                continue;
            }
            RoundScore score = evaluator.evaluate(kit, round.number(), runtime.launcher(kit, program)).score();
            scores.add(score);
            out.printf("  Rodada %d: %d/%d → %s%n", round.number(), score.passed(), score.total(),
                    score.displayPoints());
        }
        out.printf("%n  Pontuação final: %s / %s%n", ScoreCalculator.finalScore(scores), kit.maxScore());
        out.flush();
        return 0;
    }
}
