package io.github.arthurcoode.arena.daily;

import io.github.arthurcoode.arena.core.harness.CaseResult;
import io.github.arthurcoode.arena.core.harness.CaseStatus;
import io.github.arthurcoode.arena.core.harness.EvaluationResult;
import io.github.arthurcoode.arena.core.kit.Kit;
import io.github.arthurcoode.arena.core.kit.Language;
import io.github.arthurcoode.arena.core.kit.TestKind;
import io.github.arthurcoode.arena.core.testcase.TestCase;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * A prova de um desafio, em cada linguagem: a referência passa em tudo, com folga de tempo, e o
 * starter sobe, responde e falha em todos os ocultos (FAILED, nunca quebrado).
 */
public final class DailyCheck {

    /** Roda um programa do kit contra os casos. Em produção, {@link SandboxProver}. */
    @FunctionalInterface
    public interface Prover {
        EvaluationResult run(Kit kit, Language language, Path program, List<TestCase> cases, String job);
    }

    private final Prover prover;

    public DailyCheck(Prover prover) {
        this.prover = prover;
    }

    public List<String> check(Kit kit) {
        List<String> problems = new ArrayList<>();
        List<TestCase> hidden = kit.hiddenCasesUpTo(kit.lastRound());
        List<TestCase> all = new ArrayList<>(hidden);
        kit.rounds().forEach(r -> all.addAll(kit.cases(TestKind.PUBLIC, r.number())));
        long budget = kit.limits().caseTimeoutMs() / 2;
        for (Language language : kit.languages()) {
            String job = kit.id() + "-" + language.id();
            for (CaseResult result : run(kit, all, language, true, job + "-ref").cases()) {
                if (!result.passed()) {
                    problems.add(language.id() + " diverge em " + result.name() + ": " + result.status() + " "
                            + (result.detail() == null ? "" : result.detail().replaceAll("\\s+", " ")));
                } else if (result.durationMs() > budget) {
                    problems.add(language.id() + " lento em " + result.name() + ": " + result.durationMs() + " ms");
                }
            }
            run(kit, hidden, language, false, job + "-sta").cases().stream()
                    .filter(result -> result.status() != CaseStatus.FAILED)
                    .forEach(result -> problems.add("starter " + language.id() + " deveria falhar em " + result.name()
                            + ", mas deu " + result.status()));
        }
        return problems;
    }

    private EvaluationResult run(Kit kit, List<TestCase> cases, Language language, boolean reference, String job) {
        return prover.run(kit, language, reference ? kit.referenceDir(language) : kit.starterDir(language), cases, job);
    }
}
