package io.github.arthurcoode.arena.daily;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Todo modelo, em todo tema: cada regra do enunciado precisa ter um teste que a cobre. */
class LibraryTest {

    @Test
    void haModelosSuficientesParaCincoPorDiaComRodizio() {
        for (String tier : Library.TIERS) {
            assertThat(Library.of(tier)).as(tier).hasSizeGreaterThan(5);
            assertThat(Library.of(tier)).allSatisfy(t -> assertThat(t.combinations()).isGreaterThanOrEqualTo(6));
        }
    }

    @TestFactory
    Stream<DynamicTest> todaRegraTemUmCasoQueAReprova() {
        List<DynamicTest> tests = new ArrayList<>();
        for (String tier : Library.TIERS) {
            for (Library.Template template : Library.of(tier)) {
                for (int v = 0; v < template.variants().size(); v++) {
                    int variant = v;
                    Model model = template.build(variant, new Random(variant));
                    tests.add(DynamicTest.dynamicTest(tier + " " + model.id() + " tema " + variant, () -> check(model, variant)));
                }
            }
        }
        return tests.stream();
    }

    private static void check(Model model, int seed) {
        CaseGenerator.Suite suite = new CaseGenerator(model, seed).generate();
        assertThat(suite.uncovered()).as("regras sem caso que as cubra").isEmpty();
        assertThat(model.program().toString()).as("marcador sem valor").doesNotContain("{MAX}");
        for (int round = 1; round <= 3; round++) {
            int r = round;
            assertThat(suite.hidden()).filteredOn(c -> c.round() == r).as("ocultos da rodada " + r).hasSizeBetween(3, 45);
            assertThat(suite.shown()).filteredOn(c -> c.round() == r).as("públicos da rodada " + r).isNotEmpty();
        }
        assertThat(suite.hidden()).extracting(CaseGenerator.Case::name).doesNotHaveDuplicates();
        // Nenhum caso público é cópia de um oculto: senão os ocultos estariam na tela.
        assertThat(suite.shown()).extracting(c -> c.steps().toString())
                .doesNotContainAnyElementsOf(suite.hidden().stream().map(c -> c.steps().toString()).toList());
        assertThat(suite.hidden()).allSatisfy(c -> {
            Engine upTo = new Engine(model.program(), c.round(), Set.of());
            Engine full = new Engine(model.program(), 3, Set.of());
            c.steps().forEach(s -> {
                assertThat(upTo.call(s.op(), s.args())).isEqualTo(s.expect());
                assertThat(full.call(s.op(), s.args())).as("rodadas não se contradizem").isEqualTo(s.expect());
            });
        });
    }

    @Test
    void argumentoDeRodadaFuturaNaoApareceAntes() {
        for (String tier : Library.TIERS) {
            for (Library.Template template : Library.of(tier)) {
                Model model = template.build(0, new Random(1));
                CaseGenerator.Suite suite = new CaseGenerator(model, 1).generate();
                Stream.concat(suite.hidden().stream(), suite.shown().stream()).forEach(c -> c.steps().forEach(s -> {
                    Model.Op op = model.ops().stream().filter(o -> o.name().equals(s.op())).findFirst().orElseThrow();
                    op.args().stream().filter(a -> model.since(op, a) > c.round()).forEach(a ->
                            assertThat(s.args()).as(model.id() + " " + c.name()).doesNotContainKey(a.name()));
                }));
            }
        }
        Model limiter = Library.of("SENIOR").stream().map(t -> t.build(0, new Random(1))).filter(m -> m.id().equals("limitador")).findFirst().orElseThrow();
        Model.Op hit = limiter.ops().stream().filter(o -> o.name().equals("hit")).findFirst().orElseThrow();
        assertThat(limiter.since(hit, hit.args().get(0))).isEqualTo(1);
        assertThat(limiter.since(hit, hit.args().get(1))).as("cost só existe na rodada 2").isEqualTo(2);
    }

    /** Os dois furos que a sabotagem encontrou: sem estes casos, uma solução errada seria aprovada. */
    @Test
    void cobraAOrdemDoResultadoEOEstadoDesfeito() {
        Model agenda = named("JUNIOR", "agenda");
        assertThat(survives(agenda, Set.of(), "keys")).as("lista na ordem errada").isFalse();
        for (String id : List.of("razao", "versoes")) {
            assertThat(survives(named("SENIOR", id), Set.of(Engine.NO_ROLLBACK), null)).as(id + " sem desfazer").isFalse();
        }
    }

    private static Model named(String tier, String id) {
        return Library.of(tier).stream().map(t -> t.build(0, new Random(1))).filter(m -> m.id().equals(id)).findFirst().orElseThrow();
    }

    /** Uma solução com o defeito passa em todos os ocultos? */
    private static boolean survives(Model model, Set<String> disabled, String reversed) {
        String program = model.program().toString();
        Engine wrong = new Engine(reversed == null ? model.program() : reverse(model.program(), reversed), 3, disabled);
        assertThat(program).isNotEmpty();
        return new CaseGenerator(model, 5).generate().hidden().stream().allMatch(c -> {
            wrong.reset();
            return c.steps().stream().allMatch(s -> wrong.call(s.op(), s.args()).equals(s.expect()));
        });
    }

    @SuppressWarnings("unchecked")
    private static java.util.Map<String, Object> reverse(java.util.Map<String, Object> program, String name) {
        java.util.Map<String, Object> copy = (java.util.Map<String, Object>) Engine.copy(program);
        swap(copy, name);
        return copy;
    }

    @SuppressWarnings("unchecked")
    private static void swap(Object node, String name) {
        if (node instanceof java.util.Map<?, ?> map) {
            map.values().forEach(v -> swap(v, name));
        } else if (node instanceof List<?> list) {
            if (!list.isEmpty() && name.equals(list.get(0))) {
                ((List<Object>) list).set(0, name + "~");
            }
            list.forEach(v -> swap(v, name));
        }
    }

    @Test
    void mesmaSementeMesmosCasos() {
        Model model = Library.of("SENIOR").get(0).build(0, new Random(7));
        assertThat(new CaseGenerator(model, 42).generate()).isEqualTo(new CaseGenerator(model, 42).generate());
        assertThat(new CaseGenerator(model, 43).generate().hidden()).isNotEqualTo(new CaseGenerator(model, 42).generate().hidden());
    }
}
