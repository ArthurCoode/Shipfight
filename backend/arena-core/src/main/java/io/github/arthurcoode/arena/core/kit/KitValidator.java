package io.github.arthurcoode.arena.core.kit;

import io.github.arthurcoode.arena.core.harness.CaseResult;
import io.github.arthurcoode.arena.core.harness.EvaluationResult;
import io.github.arthurcoode.arena.core.harness.Harness;
import io.github.arthurcoode.arena.core.harness.ProgramLauncher;
import io.github.arthurcoode.arena.core.scoring.RoundScore;
import io.github.arthurcoode.arena.core.scoring.ScoreCalculator;
import io.github.arthurcoode.arena.core.testcase.TestCase;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Só aceita um kit que seja justo e reproduzível (seção 7.2 / ADRs 0016 e 0019):
 * <ul>
 *   <li>todos os arquivos existem e cada caso está no arquivo da sua rodada;</li>
 *   <li>nomes de caso únicos no kit inteiro;</li>
 *   <li>a {@code reference/} passa em 100% dos ocultos e dos públicos;</li>
 *   <li>a {@code reference/} usa no máximo 10% de {@code case_timeout_ms} por caso;</li>
 *   <li>a {@code reference/} dá o mesmo resultado em 3 execuções;</li>
 *   <li>cada caso oculto NOVO de cada rodada falha no {@code starter/}.</li>
 * </ul>
 *
 * <p>Roda as soluções do próprio kit, que são código confiável (regra 7 do briefing).
 */
public final class KitValidator {

    private static final int DETERMINISM_RUNS = 3;
    private static final int REFERENCE_BUDGET_DIVISOR = 10;

    private final Function<Path, ProgramLauncher> launcherFor;
    private final Harness harness;

    /** @param launcherFor cria o launcher para uma pasta de programa (reference/ ou starter/) */
    public KitValidator(Function<Path, ProgramLauncher> launcherFor, Harness harness) {
        this.launcherFor = launcherFor;
        this.harness = harness;
    }

    public record Report(
            List<String> problems,
            Map<Integer, String> casesPerRound,
            int referencePassed,
            int hiddenTotal,
            long referenceSlowestMs,
            long referenceBudgetMs,
            BigDecimal starterScore,
            BigDecimal maxScore,
            String hiddenTestsHash) {

        public boolean valid() {
            return problems.isEmpty();
        }
    }

    public Report validate(Kit kit) {
        List<String> problems = new ArrayList<>();
        List<Integer> rounds = kit.rounds().stream().map(KitRound::number).toList();

        List<Path> required = new ArrayList<>(List.of(kit.starterDir().resolve("main.py"),
                kit.referenceDir().resolve("main.py")));
        rounds.forEach(n -> required.add(kit.specFile(n)));
        required.stream()
                .filter(path -> !Files.isRegularFile(path))
                .forEach(path -> problems.add("arquivo ausente: " + kit.root().relativize(path)));

        Map<Integer, List<TestCase>> publicCases = new LinkedHashMap<>();
        Map<Integer, List<TestCase>> hiddenCases = new LinkedHashMap<>();
        Map<Integer, String> casesPerRound = new LinkedHashMap<>();
        for (int n : rounds) {
            publicCases.put(n, kit.cases(TestKind.PUBLIC, n));
            hiddenCases.put(n, kit.cases(TestKind.HIDDEN, n));
            casesPerRound.put(n, publicCases.get(n).size() + " públicos, " + hiddenCases.get(n).size() + " ocultos");
        }
        checkRoundsAndNames(publicCases, hiddenCases, problems);
        java.util.Set<String> hiddenNames = new java.util.HashSet<>();
        hiddenCases.values().forEach(cases -> cases.forEach(c -> hiddenNames.add(c.name())));
        kit.hints().keySet().stream()
                .filter(name -> !hiddenNames.contains(name))
                .sorted()
                .forEach(name -> problems.add("hints.yaml: dica para um caso oculto que não existe: " + name));

        // 1. reference: 100%, rápida e determinística.
        ProgramLauncher reference = launcherFor.apply(kit.referenceDir());
        List<TestCase> allHidden = kit.hiddenCasesUpTo(kit.lastRound());
        List<EvaluationResult> runs = new ArrayList<>();
        for (int i = 0; i < DETERMINISM_RUNS; i++) {
            runs.add(harness.run(allHidden, reference, kit.limits()));
        }
        EvaluationResult first = runs.getFirst();
        long budgetMs = kit.limits().caseTimeoutMs() / REFERENCE_BUDGET_DIVISOR;
        for (CaseResult result : first.cases()) {
            if (!result.passed()) {
                problems.add("reference falha em " + result.name() + ": " + result.status()
                        + (result.detail() == null ? "" : "\n      " + result.detail()));
            } else if (result.durationMs() > budgetMs) {
                problems.add("reference lenta em " + result.name() + ": " + result.durationMs()
                        + " ms > " + budgetMs + " ms");
            }
        }
        if (runs.stream().anyMatch(run -> !run.signature().equals(first.signature()))) {
            problems.add("reference NÃO é determinística: resultados diferentes em " + DETERMINISM_RUNS + " execuções");
        }
        List<TestCase> allPublic = publicCases.values().stream().flatMap(List::stream).toList();
        harness.run(allPublic, reference, kit.limits()).cases().stream()
                .filter(result -> !result.passed())
                .forEach(result -> problems.add("reference falha no teste público " + result.name()
                        + ": " + result.status()));

        // 2. starter: cada caso NOVO de cada rodada precisa falhar (o caso mede algo da rodada).
        ProgramLauncher starter = launcherFor.apply(kit.starterDir());
        for (int n : rounds) {
            final int round = n;
            harness.run(hiddenCases.get(n), starter, kit.limits()).cases().stream()
                    .filter(CaseResult::passed)
                    .forEach(result -> problems.add("caso novo da rodada " + round + " passa no starter: "
                            + result.name()));
        }

        // 3. pontuação esperada do starter (documentada no README).
        List<RoundScore> starterRounds = new ArrayList<>();
        for (int n : rounds) {
            EvaluationResult result = harness.run(kit.hiddenCasesUpTo(n), starter, kit.limits());
            starterRounds.add(new RoundScore(n, kit.round(n).weight(), result.passed(), result.total()));
        }

        return new Report(problems, casesPerRound, first.passed(), first.total(), first.slowestCaseMs(), budgetMs,
                ScoreCalculator.finalScore(starterRounds), kit.maxScore(), kit.hiddenTestsHash());
    }

    private static void checkRoundsAndNames(Map<Integer, List<TestCase>> publicCases,
                                            Map<Integer, List<TestCase>> hiddenCases,
                                            List<String> problems) {
        for (Map<Integer, List<TestCase>> group : List.of(publicCases, hiddenCases)) {
            group.forEach((round, cases) -> cases.stream()
                    .filter(testCase -> testCase.round() != round)
                    .forEach(testCase -> problems.add(testCase.origin() + ": round=" + testCase.round()
                            + ", mas está no arquivo da rodada " + round)));
        }
        Map<String, Long> names = java.util.stream.Stream.of(publicCases, hiddenCases)
                .flatMap(group -> group.values().stream())
                .flatMap(List::stream)
                .collect(Collectors.groupingBy(TestCase::name, LinkedHashMap::new, Collectors.counting()));
        names.forEach((name, count) -> {
            if (count > 1) {
                problems.add("nome de caso repetido: " + name);
            }
        });
    }
}
