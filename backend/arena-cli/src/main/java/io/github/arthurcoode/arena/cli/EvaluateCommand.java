package io.github.arthurcoode.arena.cli;

import io.github.arthurcoode.arena.core.evaluation.SubmissionEvaluator.RoundEvaluation;
import io.github.arthurcoode.arena.core.feedback.CaseOutcome;
import io.github.arthurcoode.arena.core.feedback.FeedbackEngine;
import io.github.arthurcoode.arena.core.feedback.FeedbackMessage;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.kit.KitLoader;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Option;

import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;

/** {@code arena evaluate --kit kits/api-tarefas --round 3 --submission ./minha-solucao.zip} (roda no sandbox) */
@Command(name = "evaluate", mixinStandardHelpOptions = true,
        description = "Avalia uma submissão contra os testes ocultos da rodada (cumulativo 1..N).")
final class EvaluateCommand implements Callable<Integer> {

    @CommandLine.Spec
    CommandLine.Model.CommandSpec spec;

    @Option(names = "--kit", required = true, description = "Pasta do kit.")
    Path kitDir;

    @Option(names = "--round", required = true, description = "Número da rodada.")
    int round;

    @Option(names = "--submission", required = true, description = "Pasta ou .zip da submissão.")
    Path submission;

    @Option(names = "--show-stderr", description = "Mostra o stderr do programa (só para o organizador).")
    boolean showStderr;

    @Mixin
    RuntimeOptions runtime;

    @Override
    public Integer call() {
        Kit kit = KitLoader.load(kitDir);
        PrintWriter out = spec.commandLine().getOut();
        RuntimeOptions.Evaluation run = runtime.evaluate(kit, round, submission, spec.commandLine().getErr());
        RoundEvaluation evaluation = run.result();

        out.printf("%nRodada %d — testes ocultos das rodadas 1..%d%n%n", round, round);
        Output.printResults(out, evaluation.result().cases());
        List<FeedbackMessage> feedback = new FeedbackEngine(kit.hints(), kit.limits().caseTimeoutMs()).explain(round,
                evaluation.result().cases().stream().map(CaseOutcome::of).toList(), List.of(),
                FeedbackEngine.Visibility.HIDDEN, null);
        if (!feedback.isEmpty()) {
            out.println();
            feedback.forEach(message -> out.println("  • " + message.text()));
        }
        out.printf("%n  Aprovados: %d/%d%n", evaluation.score().passed(), evaluation.score().total());
        out.printf("  Pontos da rodada %d: %s (peso %s)%n", round, evaluation.score().displayPoints(),
                displayWeight(kit.round(round).weight()));
        out.printf("  kit: %s %s | harness: %s%n", kit.id(), evaluation.kitVersion(), evaluation.harnessVersion());
        out.printf("  hidden_tests_hash: %s%n", evaluation.hiddenTestsHash());
        out.printf("  submission_sha256: %s%n", run.submissionSha256());
        out.printf("  runtime: %s%n", evaluation.runtime());
        String stderr = evaluation.result().stderr();
        if (showStderr && !stderr.isBlank()) {
            out.println();
            out.println("--- stderr (uso do organizador) ---");
            out.println(stderr.length() > 4000 ? stderr.substring(stderr.length() - 4000) : stderr);
        }
        out.flush();
        return 0;
    }

    /** O Jackson normaliza 1.0 para 1; exibe sempre com ao menos uma casa, como o kit.yaml. */
    private static String displayWeight(java.math.BigDecimal weight) {
        return (weight.scale() < 1 ? weight.setScale(1) : weight).toPlainString();
    }
}
