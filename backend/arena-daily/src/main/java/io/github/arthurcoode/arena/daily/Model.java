package io.github.arthurcoode.arena.daily;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Um modelo de desafio já com tema e parâmetros aplicados. O texto é uma S-expression:
 * <pre>
 * (model "id" (title ..) (summary ..) (rounds ("Nome" segundos) ..) (state nome expr)
 *   (op rodada "nome" "descrição" ((arg "texto do argumento" valores-de-teste...) ..) comandos..))
 * </pre>
 * Nos comandos, {@code (rule "id" rodada "texto" ...)} é uma exigência do enunciado. O mesmo texto
 * que o jogador lê fica ao lado do código que a cobra: os dois não têm como divergir em silêncio.
 */
public final class Model {

    public record Round(String title, int seconds) {
    }

    /** Uma exigência: operação nova ou regra. */
    public record Rule(String id, int round, String op, String text) {
    }

    public record Arg(String name, String text, List<Object> values) {
    }

    public record Op(String name, int round, String text, List<Arg> args) {
    }

    /** Valor de teste "argumento não enviado". */
    public static final Object ABSENT = new Object();

    private final String id;
    private final String title;
    private final String summary;
    private final List<Round> rounds = new ArrayList<>();
    private final List<Op> ops = new ArrayList<>();
    private final List<Rule> rules = new ArrayList<>();
    private final Map<String, Object> program = new LinkedHashMap<>();

    /** Símbolo (variável ou nome), diferente de um texto entre aspas. */
    private record Sym(String name) {
    }

    private Model(List<Object> root) {
        if (!new Sym("model").equals(root.get(0))) {
            throw new IllegalArgumentException("esperava (model ...)");
        }
        id = (String) root.get(1);
        String foundTitle = null;
        String foundSummary = null;
        List<Object> state = new ArrayList<>();
        List<Object> code = new ArrayList<>();
        for (Object part : root.subList(2, root.size())) {
            List<Object> p = list(part);
            switch (((Sym) p.get(0)).name()) {
                case "title" -> foundTitle = (String) p.get(1);
                case "summary" -> foundSummary = (String) p.get(1);
                case "rounds" -> p.subList(1, p.size()).forEach(r ->
                        rounds.add(new Round((String) list(r).get(0), ((Long) list(r).get(1)).intValue())));
                case "state" -> state.add(new ArrayList<>(java.util.Arrays.asList(((Sym) p.get(1)).name(), expr(p.get(2), ""))));
                case "op" -> code.add(op(p));
                default -> throw new IllegalArgumentException(id + ": parte desconhecida " + p.get(0));
            }
        }
        title = foundTitle;
        summary = foundSummary;
        program.put("state", state);
        program.put("ops", code);
        if (rounds.size() != 3 || title == null || summary == null) {
            throw new IllegalArgumentException(id + ": precisa de título, resumo e 3 rodadas");
        }
        long distinct = rules.stream().map(Rule::id).distinct().count();
        if (distinct != rules.size()) {
            throw new IllegalArgumentException(id + ": regra com id repetido");
        }
    }

    public static Model parse(String text) {
        Reader reader = new Reader(text);
        Object root = reader.next();
        reader.end();
        return new Model(list(root));
    }

    private Map<String, Object> op(List<Object> p) {
        int round = ((Long) p.get(1)).intValue();
        String name = (String) p.get(2);
        String text = (String) p.get(3);
        List<Arg> args = new ArrayList<>();
        for (Object a : list(p.get(4))) {
            List<Object> arg = list(a);
            List<Object> values = new ArrayList<>();
            for (Object v : arg.subList(2, arg.size())) {
                values.add(new Sym("absent").equals(v) ? ABSENT : constant(v));
            }
            args.add(new Arg(((Sym) arg.get(0)).name(), (String) arg.get(1), values));
        }
        ops.add(new Op(name, round, text, args));
        rules.add(new Rule(name, round, name, text));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", name);
        out.put("round", (long) round);
        out.put("args", new ArrayList<Object>(args.stream().map(Arg::name).toList()));
        out.put("body", block(p.subList(5, p.size()), name));
        return out;
    }

    private List<Object> block(List<Object> statements, String op) {
        List<Object> out = new ArrayList<>();
        for (Object statement : statements) {
            List<Object> s = list(statement);
            String head = ((Sym) s.get(0)).name();
            List<Object> code = new ArrayList<>(List.of(head));
            switch (head) {
                case "let", "set" -> {
                    code.add(((Sym) s.get(1)).name());
                    code.add(expr(s.get(2), op));
                }
                case "for" -> {
                    code.add(((Sym) s.get(1)).name());
                    code.add(expr(s.get(2), op));
                    code.addAll(block(s.subList(3, s.size()), op));
                }
                case "when" -> {
                    code.add(expr(s.get(1), op));
                    code.addAll(block(s.subList(2, s.size()), op));
                }
                case "rule" -> {
                    rule(s, op);
                    code.add(s.get(1));
                    code.add(s.get(2));
                    code.addAll(block(s.subList(4, s.size()), op));
                }
                case "put", "del", "push", "return" -> s.subList(1, s.size()).forEach(x -> code.add(expr(x, op)));
                case "fail" -> code.add((String) s.get(1));
                default -> throw new IllegalArgumentException(id + ": comando desconhecido " + head);
            }
            out.add(code);
        }
        return out;
    }

    private void rule(List<Object> s, String op) {
        rules.add(new Rule((String) s.get(1), ((Long) s.get(2)).intValue(), op, (String) s.get(3)));
    }

    private Object expr(Object node, String op) {
        if (node instanceof Sym sym) {
            return switch (sym.name()) {
                case "true" -> true;
                case "false" -> false;
                case "null" -> null;
                default -> new ArrayList<Object>(List.of("$", sym.name()));
            };
        }
        if (!(node instanceof List)) {
            return node;
        }
        List<Object> e = list(node);
        String head = ((Sym) e.get(0)).name();
        List<Object> out = new ArrayList<>(List.of(head));
        switch (head) {
            case "opt" -> { // (opt "id" rodada "texto" com sem)
                rule(e, op);
                out.add(e.get(1));
                out.add(e.get(2));
                out.add(expr(e.get(4), op));
                out.add(expr(e.get(5), op));
            }
            case "filter", "each", "any", "all", "sum", "count", "find", "sort" -> {
                out.add(((Sym) e.get(1)).name());
                e.subList(2, e.size()).forEach(x -> out.add(expr(x, op)));
            }
            default -> e.subList(1, e.size()).forEach(x -> out.add(expr(x, op)));
        }
        return out;
    }

    /** Valor de teste: literal, (list ..), (map ..) ou (rep "a" n). */
    private Object constant(Object node) {
        if (node instanceof Sym sym) {
            return switch (sym.name()) {
                case "true" -> true;
                case "false" -> false;
                case "null" -> null;
                default -> throw new IllegalArgumentException(id + ": valor de teste inválido " + sym.name());
            };
        }
        if (!(node instanceof List)) {
            return node;
        }
        List<Object> e = list(node);
        String head = ((Sym) e.get(0)).name();
        List<Object> a = new ArrayList<>();
        e.subList(1, e.size()).forEach(x -> a.add(constant(x)));
        return switch (head) {
            case "list" -> a;
            case "rep" -> ((String) a.get(0)).repeat(((Long) a.get(1)).intValue());
            case "+" -> (Long) a.get(0) + (Long) a.get(1);
            case "map" -> {
                Map<String, Object> m = new LinkedHashMap<>();
                for (int i = 0; i < a.size(); i += 2) {
                    m.put((String) a.get(i), a.get(i + 1));
                }
                yield m;
            }
            default -> throw new IllegalArgumentException(id + ": valor de teste inválido " + head);
        };
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object value) {
        return (List<Object>) value;
    }

    public String id() {
        return id;
    }

    public String title() {
        return title;
    }

    public String summary() {
        return summary;
    }

    public List<Round> rounds() {
        return List.copyOf(rounds);
    }

    public List<Op> ops() {
        return List.copyOf(ops);
    }

    public List<Rule> rules() {
        return List.copyOf(rules);
    }

    /**
     * A rodada em que o argumento passa a fazer diferença. Um argumento só usado por regras da
     * rodada 2 não pode aparecer no enunciado nem nos testes da rodada 1.
     */
    public int since(Op op, Arg arg) {
        if (!arg.values().contains(ABSENT)) {
            return op.round(); // obrigatório: acompanha a operação desde o início
        }
        Map<?, ?> code = list(program.get("ops")).stream().map(o -> (Map<?, ?>) o)
                .filter(o -> o.get("name").equals(op.name())).findFirst().orElseThrow();
        return Math.max(op.round(), Math.min(rounds.size(), firstUse(code.get("body"), arg.name(), op.round())));
    }

    private static int firstUse(Object node, String name, int round) {
        if (!(node instanceof List<?> l) || l.isEmpty()) {
            return Integer.MAX_VALUE;
        }
        if ("$".equals(l.get(0)) && name.equals(l.get(1))) {
            return round;
        }
        int inner = "rule".equals(l.get(0)) || "opt".equals(l.get(0)) ? Math.max(round, ((Long) l.get(2)).intValue()) : round;
        return l.stream().mapToInt(x -> firstUse(x, name, inner)).min().orElse(Integer.MAX_VALUE);
    }

    public Map<String, Object> program() {
        return program;
    }

    private static final class Reader {
        private final String text;
        private int at;

        Reader(String text) {
            this.text = text;
        }

        private void skip() {
            while (at < text.length()) {
                if (Character.isWhitespace(text.charAt(at))) {
                    at++;
                } else if (text.charAt(at) == ';') {
                    at = text.indexOf('\n', at) < 0 ? text.length() : text.indexOf('\n', at);
                } else {
                    return;
                }
            }
        }

        Object next() {
            skip();
            char c = text.charAt(at);
            if (c == '(') {
                at++;
                List<Object> out = new ArrayList<>();
                for (skip(); text.charAt(at) != ')'; skip()) {
                    out.add(next());
                }
                at++;
                return out;
            }
            if (c == '"') {
                StringBuilder out = new StringBuilder();
                for (at++; text.charAt(at) != '"'; at++) {
                    char s = text.charAt(at);
                    if (s == '\\') {
                        s = switch (text.charAt(++at)) {
                            case 'n' -> '\n';
                            case 't' -> '\t';
                            default -> text.charAt(at);
                        };
                    }
                    out.append(s);
                }
                at++;
                return out.toString();
            }
            int from = at;
            while (at < text.length() && !Character.isWhitespace(text.charAt(at)) && "()\";".indexOf(text.charAt(at)) < 0) {
                at++;
            }
            String token = text.substring(from, at);
            return token.matches("-?\\d+") ? (Object) Long.parseLong(token) : new Sym(token);
        }

        void end() {
            skip();
            if (at != text.length()) {
                throw new IllegalArgumentException("texto sobrando depois do modelo, posição " + at);
            }
        }
    }
}
