package io.github.arthurcoode.arena.daily;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Cria os casos de teste por MUTAÇÃO. Para cada exigência da rodada (regra, operação ou operador
 * que alguém trocaria por engano), procura uma sequência de comandos cuja resposta MUDA se aquela exigência for tirada
 * da solução. Um caso assim não existe por enfeite: ele reprova quem esqueceu aquela regra.
 *
 * <p>Duas garantias em todo caso da rodada N:
 * <ul>
 *   <li>a solução só com as rodadas 1..N passa (ninguém precisa adivinhar a rodada seguinte);</li>
 *   <li>a solução completa também passa (uma rodada nunca contradiz outra; seção 7.2).</li>
 * </ul>
 */
public final class CaseGenerator {

    private static final int ATTEMPTS = 200_000;
    private static final int POOL = 2500;
    private static final int MAX_STEPS = 14;

    public record Step(String op, Map<String, Object> args, Map<String, Object> expect) {
    }

    public record Case(String name, int round, String rule, List<Step> steps) {
    }

    public record Suite(List<Case> hidden, List<Case> shown, List<String> uncovered) {
    }

    private record Call(String op, Map<String, Object> args) {
    }

    /** Uma versão errada da solução: sem uma regra, ou com uma comparação trocada. */
    private record Mutant(String label, String rule, Map<String, Object> program, Set<String> disabled, boolean required) {
    }

    private final Model model;
    private final Random random;

    public CaseGenerator(Model model, long seed) {
        this.model = model;
        this.random = new Random(seed); // algoritmo especificado pela linguagem: igual em toda máquina
    }

    public Suite generate() {
        List<Case> hidden = new ArrayList<>();
        List<Case> shown = new ArrayList<>();
        List<String> uncovered = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int last = model.rounds().size();
        for (int round = 1; round <= last; round++) {
            List<Mutant> mutants = mutants(round);
            int index = 0;
            List<Scenario> pool = pool(round, last);
            List<Case> ofRound = new ArrayList<>();
            for (Mutant mutant : mutants) {
                // Um caso que já existe nesta rodada pode matar este mutante de limite também.
                if (!mutant.required() && kills(ofRound, mutant, round)) {
                    continue;
                }
                List<Call> calls = mutant.required() ? search(mutant, round, last, seen) : fromPool(pool, mutant, round, last, seen);
                if (calls == null) {
                    // Um caso igual já existe para outra regra? Então esta também está coberta.
                    if (mutant.required() && !kills(ofRound, mutant, round)) {
                        uncovered.add(mutant.label() + " (rodada " + round + ")");
                    }
                    continue;
                }
                seen.add(calls.toString());
                ofRound.add(toCase("r" + round + "_" + mutant.rule() + (mutant.required() ? "" : "_" + ++index), round,
                        mutant.rule(), calls, last));
            }
            hidden.addAll(ofRound);
            // Públicos: OUTROS casos, para as primeiras exigências da rodada. Mostram o formato e não pontuam.
            mutants.stream().filter(Mutant::required).limit(3).forEach(mutant -> {
                List<Call> calls = search(mutant, ofRound.getFirst().round(), last, seen);
                if (calls != null) {
                    seen.add(calls.toString());
                    shown.add(toCase("pub_r" + ofRound.getFirst().round() + "_" + mutant.rule(), ofRound.getFirst().round(),
                            mutant.rule(), calls, last));
                }
            });
        }
        return new Suite(hidden, shown, uncovered);
    }

    private List<Mutant> mutants(int round) {
        List<Mutant> out = new ArrayList<>();
        model.rules().stream().filter(rule -> rule.round() == round)
                .forEach(rule -> out.add(new Mutant(rule.id(), rule.id(), model.program(), Set.of(rule.id()), true)));
        for (Model.Rule rule : model.rules()) {
            if (rule.round() != round) {
                continue;
            }
            List<Object> code = find(model.program(), rule.id());
            // Quem esquece de desfazer uma operação que falha no meio (lotes e transações).
            if (rule.id().equals(rule.op())) {
                out.add(new Mutant(rule.id() + " sem desfazer", rule.id(), model.program(), Set.of(Engine.NO_ROLLBACK), false));
            }
            int total = code == null ? 0 : comparisons(code, -1, rule.id());
            for (int i = 0; i < total; i++) {
                @SuppressWarnings("unchecked")
                Map<String, Object> copy = (Map<String, Object>) Engine.copy(model.program());
                comparisons(find(copy, rule.id()), i, rule.id());
                out.add(new Mutant(rule.id() + " troca " + i, rule.id(), copy, Set.of(), false));
            }
        }
        return out;
    }

    /** O trecho de código da regra (ou o corpo da operação). */
    @SuppressWarnings("unchecked")
    private static List<Object> find(Object node, String id) {
        if (node instanceof Map<?, ?> map) {
            if (id.equals(map.get("name"))) {
                return (List<Object>) map.get("body");
            }
            for (Object value : map.values()) {
                List<Object> found = find(value, id);
                if (found != null) {
                    return found;
                }
            }
        } else if (node instanceof List<?> list) {
            if (list.size() > 2 && ("rule".equals(list.get(0)) || "opt".equals(list.get(0))) && id.equals(list.get(1))) {
                return (List<Object>) list;
            }
            for (Object item : list) {
                List<Object> found = find(item, id);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** Erros plausíveis de quem implementa: limite deslocado, ordem invertida, conta ou condição trocada. */
    private static final Map<String, String> SWAP = Map.ofEntries(Map.entry("<", "<="), Map.entry("<=", "<"), Map.entry(">", ">="),
            Map.entry(">=", ">"), Map.entry("sort", "sort~"), Map.entry("keys", "keys~"), Map.entry("+", "-"), Map.entry("-", "+"),
            Map.entry("and", "or"), Map.entry("or", "and"));

    /** Conta as comparações de limite do trecho; com {@code target} >= 0, troca a de número target. */
    @SuppressWarnings("unchecked")
    private static int comparisons(List<Object> code, int target, String owner) {
        int[] count = {0};
        walk(code, target, owner, count);
        return count[0];
    }

    @SuppressWarnings("unchecked")
    private static void walk(List<Object> code, int target, String owner, int[] count) {
        if (code.isEmpty()) {
            return;
        }
        Object head = code.get(0);
        // Regras aninhadas têm os seus próprios mutantes.
        if (("rule".equals(head) || "opt".equals(head)) && !owner.equals(code.get(1))) {
            return;
        }
        if (head instanceof String s && SWAP.containsKey(s) && code.size() >= 2) {
            if (count[0]++ == target) {
                code.set(0, SWAP.get(s));
            }
        }
        for (Object item : code) {
            if (item instanceof List<?>) {
                walk((List<Object>) item, target, owner, count);
            }
        }
    }

    private boolean kills(List<Case> cases, Mutant mutant, int round) {
        return cases.stream().anyMatch(c -> {
            List<Call> calls = c.steps().stream().map(s -> new Call(s.op(), s.args())).toList();
            return !matches(run(calls, model.program(), round, Set.of()), attempt(calls, mutant, round));
        });
    }

    private List<Call> search(Mutant mutant, int round, int last, Set<String> seen) {
        List<Model.Op> ops = model.ops().stream().filter(op -> op.round() <= round).toList();
        Model.Rule rule = model.rules().stream().filter(r -> r.id().equals(mutant.rule())).findFirst().orElseThrow();
        Model.Op focus = model.ops().stream().filter(op -> op.name().equals(rule.op())).findFirst().orElseThrow();
        List<Model.Op> writers = ops.stream().filter(op -> writes(find(model.program(), op.name()))).toList();
        int repeated = 0;
        for (int i = 0; i < ATTEMPTS; i++) {
            List<Call> calls = scenario(focus, ops, writers, round);
            if (!useful(calls, mutant, round, last)) {
                continue;
            }
            List<Call> small = shrink(calls, mutant, round, last);
            if (!seen.contains(small.toString())) {
                return small;
            }
            // O caso mínimo já foi usado por outra regra: depois de insistir, desiste.
            if (++repeated > 60) {
                return null;
            }
        }
        return null;
    }

    private List<Call> scenario(Model.Op focus, List<Model.Op> ops, List<Model.Op> writers, int round) {
        int length = 1 + random.nextInt(MAX_STEPS);
        List<Call> calls = new ArrayList<>();
        Engine world = new Engine(model.program(), round, Set.of());
        for (int n = 0; n < length; n++) {
            // Consultas não mudam nada: no meio do cenário quase só entram operações que escrevem.
            List<Model.Op> pool = n < length - 1 && random.nextInt(5) > 0 ? writers : ops;
            Call call = randomCall(random.nextInt(3) == 0 ? focus : pool.get(random.nextInt(pool.size())), round);
            // No meio do caminho, prefere comandos que dão certo: é assim que se chega a um estado
            // interessante (ex.: duas reservas abertas). Um comando recusado não altera o estado.
            boolean ok = Boolean.TRUE.equals(world.call(call.op(), call.args()).get("ok"));
            for (int retry = 0; !ok && retry < 8 && n < length - 1; retry++) {
                call = randomCall(writers.get(random.nextInt(writers.size())), round);
                ok = Boolean.TRUE.equals(world.call(call.op(), call.args()).get("ok"));
            }
            calls.add(call);
        }
        return calls;
    }

    private record Scenario(List<Call> calls, List<Object> answers) {
    }

    /**
     * Cenários sorteados uma vez por rodada e reaproveitados por todos os mutantes de operador. Muitos
     * desses mutantes são equivalentes (nada os distingue da solução certa): sortear de novo para
     * cada um custaria minutos por desafio.
     */
    private List<Scenario> pool(int round, int last) {
        List<Model.Op> ops = model.ops().stream().filter(op -> op.round() <= round).toList();
        List<Model.Op> writers = ops.stream().filter(op -> writes(find(model.program(), op.name()))).toList();
        List<Model.Op> fresh = ops.stream().filter(op -> op.round() == round).toList();
        List<Scenario> out = new ArrayList<>();
        for (int i = 0; i < POOL; i++) {
            List<Model.Op> focus = fresh.isEmpty() || random.nextInt(4) == 0 ? ops : fresh;
            List<Call> calls = scenario(focus.get(random.nextInt(focus.size())), ops, writers, round);
            List<Object> answers = run(calls, model.program(), round, Set.of());
            if (answers.equals(run(calls, model.program(), last, Set.of()))
                    && answers.stream().noneMatch(x -> "UNKNOWN_OP".equals(((Map<?, ?>) x).get("error")))) {
                out.add(new Scenario(calls, answers));
            }
        }
        out.sort(java.util.Comparator.comparingInt(x -> x.calls().size())); // prefere o mais curto
        return out;
    }

    private List<Call> fromPool(List<Scenario> pool, Mutant mutant, int round, int last, Set<String> seen) {
        int repeated = 0;
        for (Scenario scenario : pool) {
            if (matches(scenario.answers(), attempt(scenario.calls(), mutant, round))) {
                continue;
            }
            List<Call> small = shrink(scenario.calls(), mutant, round, last);
            if (!seen.contains(small.toString())) {
                return small;
            }
            if (++repeated > 20) {
                return null;
            }
        }
        return null;
    }

    private static boolean writes(Object code) {
        return code instanceof List<?> list && (!list.isEmpty() && list.getFirst() instanceof String head
                && Set.of("set", "put", "push", "del").contains(head) || list.stream().anyMatch(CaseGenerator::writes));
    }

    private Call randomCall(Model.Op op, int round) {
        Map<String, Object> args = new LinkedHashMap<>();
        for (Model.Arg arg : op.args()) {
            Object value = arg.values().get(random.nextInt(arg.values().size()));
            if (value != Model.ABSENT && model.since(op, arg) <= round) {
                args.put(arg.name(), value);
            }
        }
        return new Call(op.name(), args);
    }

    private boolean useful(List<Call> calls, Mutant mutant, int round, int last) {
        List<Object> now = run(calls, model.program(), round, Set.of());
        return !matches(now, attempt(calls, mutant, round))
                && now.equals(run(calls, model.program(), last, Set.of()))
                // O starter responde UNKNOWN_OP a tudo: um caso que espera isso passaria nele.
                && now.stream().noneMatch(answer -> "UNKNOWN_OP".equals(((Map<?, ?>) answer).get("error")));
    }

    /** Tira passos enquanto o caso continuar útil: um caso curto é mais fácil de entender e depurar. */
    private List<Call> shrink(List<Call> calls, Mutant mutant, int round, int last) {
        List<Call> best = new ArrayList<>(calls);
        for (int i = best.size() - 1; i >= 0 && best.size() > 1; i--) {
            List<Call> shorter = new ArrayList<>(best);
            shorter.remove(i);
            if (useful(shorter, mutant, round, last)) {
                best = shorter;
            }
        }
        return best;
    }

    private static List<Object> attempt(List<Call> calls, Mutant mutant, int round) {
        try {
            return run(calls, mutant.program(), round, mutant.disabled());
        } catch (RuntimeException e) {
            return List.of(); // sem a regra, a solução quebra: também é uma resposta diferente
        }
    }

    private static List<Object> run(List<Call> calls, Map<String, Object> program, int round, Set<String> disabled) {
        Engine engine = new Engine(program, round, disabled);
        List<Object> out = new ArrayList<>();
        for (Call call : calls) {
            out.add(engine.call(call.op(), call.args()));
        }
        return out;
    }

    /** A mesma comparação do harness (seção 8.3): campo a mais na resposta não reprova. */
    private static boolean matches(Object expected, Object actual) {
        if (expected instanceof Map<?, ?> e) {
            return actual instanceof Map<?, ?> a
                    && e.entrySet().stream().allMatch(x -> a.containsKey(x.getKey()) && matches(x.getValue(), a.get(x.getKey())));
        }
        if (expected instanceof List<?> e) {
            return actual instanceof List<?> a && e.size() == a.size()
                    && java.util.stream.IntStream.range(0, e.size()).allMatch(i -> matches(e.get(i), a.get(i)));
        }
        return java.util.Objects.equals(expected, actual);
    }

    @SuppressWarnings("unchecked")
    private Case toCase(String name, int round, String rule, List<Call> calls, int last) {
        List<Object> answers = run(calls, model.program(), last, Set.of());
        List<Step> steps = new ArrayList<>();
        for (int i = 0; i < calls.size(); i++) {
            steps.add(new Step(calls.get(i).op(), calls.get(i).args(), (Map<String, Object>) answers.get(i)));
        }
        return new Case(name, round, rule, steps);
    }
}
