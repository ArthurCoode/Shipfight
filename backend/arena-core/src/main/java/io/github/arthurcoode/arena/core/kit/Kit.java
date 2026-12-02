package io.github.arthurcoode.arena.core.kit;

import io.github.arthurcoode.arena.core.testcase.TestCase;
import io.github.arthurcoode.arena.core.testcase.TestCaseParser;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Um kit de desafio carregado do disco (seção 7). É imutável: qualquer mudança nos testes
 * exige uma nova {@code version}.
 */
public record Kit(
        Path root,
        String id,
        String version,
        String title,
        String language,
        String runtimeImage,
        List<String> entrypoint,
        KitLimits limits,
        List<KitRound> rounds,
        Map<String, String> hints,
        boolean ranked,
        String tier,
        LocalDate day,
        String summary,
        List<Language> languages,
        boolean multiLanguage) {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** @param hints dicas por nome de caso ({@code hints.yaml}, opcional; seção 15)
     *  @param ranked kit competitivo: os duelos valem rating (ADR 0027)
     *  @param tier   faixa do desafio; null = aceita qualquer uma
     *  @param day    dia do desafio diário; null = permanente (ADR 0030)
     *  @param multiLanguage starter e referência em subpastas por linguagem */
    public Kit {
        entrypoint = List.copyOf(entrypoint);
        rounds = List.copyOf(rounds);
        hints = Map.copyOf(hints);
        languages = List.copyOf(languages);
    }

    public KitRound round(int number) {
        return rounds.stream()
                .filter(round -> round.number() == number)
                .findFirst()
                .orElseThrow(() -> new KitException("o kit não tem rodada " + number));
    }

    public int lastRound() {
        return rounds.getLast().number();
    }

    public Path testsFile(TestKind kind, int round) {
        return root.resolve("tests").resolve(kind.directory()).resolve("round-" + round + ".jsonl");
    }

    public List<TestCase> cases(TestKind kind, int round) {
        return TestCaseParser.parse(testsFile(kind, round));
    }

    /** Avaliação cumulativa (seção 7.2): a rodada N roda os testes ocultos das rodadas 1..N. */
    public List<TestCase> hiddenCasesUpTo(int round) {
        round(round);
        List<TestCase> cases = new ArrayList<>();
        for (int n = 1; n <= round; n++) {
            cases.addAll(cases(TestKind.HIDDEN, n));
        }
        return cases;
    }

    public Path referenceDir() {
        return root.resolve("reference");
    }

    public Path starterDir() {
        return root.resolve("starter");
    }

    public Path referenceDir(Language language) {
        return multiLanguage ? referenceDir().resolve(language.id()) : referenceDir();
    }

    public Path starterDir(Language language) {
        return multiLanguage ? starterDir().resolve(language.id()) : starterDir();
    }

    /** Kits de uma linguagem só (antes da ADR 0030) declaram a própria imagem e o próprio comando. */
    public String image(Language language) {
        return multiLanguage ? language.image() : runtimeImage;
    }

    public List<String> command(Language language) {
        return multiLanguage ? language.command() : entrypoint;
    }

    public Path specFile(int round) {
        return root.resolve("spec").resolve("round-" + round + ".md");
    }

    public String hiddenTestsHash() {
        return TreeHash.sha256(root.resolve("tests").resolve(TestKind.HIDDEN.directory()));
    }

    /** Pontuação máxima: soma de 100 × peso de cada rodada. */
    public BigDecimal maxScore() {
        return rounds.stream()
                .map(round -> HUNDRED.multiply(round.weight()))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2);
    }
}
