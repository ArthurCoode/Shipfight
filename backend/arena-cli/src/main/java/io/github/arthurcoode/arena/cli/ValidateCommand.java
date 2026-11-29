package io.github.arthurcoode.arena.cli;

import io.github.arthurcoode.arena.core.harness.Harness;
import io.github.arthurcoode.arena.core.harness.LocalProcessLauncher;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.kit.KitLoader;
import io.github.arthurcoode.arena.core.kit.KitValidator;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.concurrent.Callable;

/**
 * Valida o kit. Não exige --trusted: só roda {@code reference/} e {@code starter/}, que são
 * código do próprio kit.
 */
@Command(name = "validate", mixinStandardHelpOptions = true, description = "Valida um kit de desafio.")
final class ValidateCommand implements Callable<Integer> {

    @CommandLine.Spec
    CommandLine.Model.CommandSpec spec;

    @Option(names = "--kit", required = true, description = "Pasta do kit.")
    Path kitDir;

    @Option(names = "--python", description = "Executável do Python (padrão: ARENA_PYTHON, python ou python3).")
    String python = LocalProcessLauncher.defaultPython();

    @Override
    public Integer call() {
        Kit kit = KitLoader.load(kitDir);
        KitValidator validator = new KitValidator(
                dir -> new LocalProcessLauncher(dir, kit.entrypoint(), python), new Harness());
        KitValidator.Report report = validator.validate(kit);

        PrintWriter out = spec.commandLine().getOut();
        out.printf("%nValidando o kit %s %s%n%n", kit.id(), kit.version());
        report.casesPerRound().forEach((round, counts) -> out.printf("  rodada %d: %s%n", round, counts));
        out.printf("  reference: %d/%d ocultos, mais lento %d ms (limite %d ms)%n",
                report.referencePassed(), report.hiddenTotal(), report.referenceSlowestMs(), report.referenceBudgetMs());
        out.printf("  starter: %s / %s pontos%n", report.starterScore(), report.maxScore());
        out.printf("  hidden_tests_hash: %s%n", report.hiddenTestsHash());
        if (!report.valid()) {
            out.printf("%n%d problema(s):%n", report.problems().size());
            report.problems().forEach(problem -> out.println("  - " + problem));
            out.flush();
            return 1;
        }
        out.println();
        out.println("Kit válido.");
        out.flush();
        return 0;
    }
}
