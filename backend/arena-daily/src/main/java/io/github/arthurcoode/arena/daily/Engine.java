package io.github.arthurcoode.arena.daily;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Executa um desafio descrito na linguagem de modelos (ADR 0030). É o oráculo que calcula as
 * respostas esperadas e também, copiado como está, a solução de referência em Java.
 * Por isso só usa a biblioteca padrão. Valores: Map, List, Long, String, Boolean e null.
 */
public final class Engine {

    private static final class Fail extends RuntimeException {
        Fail(String code) {
            super(code, null, false, false);
        }
    }

    private static final class Return extends RuntimeException {
        final transient Object value;

        Return(Object value) {
            super(null, null, false, false);
            this.value = value;
        }
    }

    /** Só para os mutantes do gerador: simula quem esquece de desfazer uma operação que falhou. */
    static final String NO_ROLLBACK = "#sem-desfazer";

    private final Map<String, Object> program;
    private final int round;
    private final Set<String> disabled;
    private Map<String, Object> state;
    private Map<String, Object> vars;

    public Engine(Map<String, Object> program, int round, Set<String> disabled) {
        this.program = program;
        this.round = round;
        this.disabled = disabled;
        reset();
    }

    public void reset() {
        state = new LinkedHashMap<>();
        vars = new LinkedHashMap<>();
        for (Object entry : list(program.get("state"))) {
            state.put((String) list(entry).get(0), eval(list(entry).get(1)));
        }
    }

    /** A resposta completa, sem o id: {ok, data} ou {ok, error}. */
    public Map<String, Object> call(String name, Map<String, Object> args) {
        Map<String, Object> op = null;
        for (Object candidate : list(program.get("ops"))) {
            Map<String, Object> c = map(candidate);
            if (c.get("name").equals(name) && on(name, c.get("round"))) {
                op = c;
            }
        }
        if (op == null) {
            return error("UNKNOWN_OP");
        }
        Map<String, Object> before = map(copy(state));
        vars = new LinkedHashMap<>();
        for (Object arg : list(op.get("args"))) {
            vars.put((String) arg, copy(args.get((String) arg)));
        }
        Object data = null;
        try {
            block(list(op.get("body")));
        } catch (Return r) {
            data = copy(r.value);
        } catch (Fail f) {
            if (!disabled.contains(NO_ROLLBACK)) {
                state = before; // toda operação que falha não altera nada
            }
            return error(f.getMessage());
        }
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("ok", true);
        answer.put("data", data);
        return answer;
    }

    private static Map<String, Object> error(String code) {
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("ok", false);
        answer.put("error", code);
        return answer;
    }

    private boolean on(String id, Object since) {
        return (Long) since <= round && !disabled.contains(id);
    }

    private void block(List<Object> statements) {
        for (Object statement : statements) {
            exec(list(statement));
        }
    }

    private void exec(List<Object> s) {
        switch ((String) s.get(0)) {
            case "let" -> vars.put((String) s.get(1), eval(s.get(2)));
            case "set" -> state.put((String) s.get(1), eval(s.get(2)));
            case "put" -> map(eval(s.get(1))).put((String) eval(s.get(2)), eval(s.get(3)));
            case "del" -> map(eval(s.get(1))).remove((String) eval(s.get(2)));
            case "push" -> list(eval(s.get(1))).add(eval(s.get(2)));
            case "when" -> {
                if (bool(s.get(1))) {
                    block(s.subList(2, s.size()));
                }
            }
            case "for" -> {
                for (Object item : new ArrayList<>(list(eval(s.get(2))))) {
                    vars.put((String) s.get(1), item);
                    block(s.subList(3, s.size()));
                }
            }
            case "rule" -> {
                if (on((String) s.get(1), s.get(2))) {
                    block(s.subList(3, s.size()));
                }
            }
            case "return" -> throw new Return(eval(s.get(1)));
            case "fail" -> throw new Fail((String) s.get(1));
            default -> throw new IllegalStateException("comando " + s.get(0));
        }
    }

    private Object eval(Object node) {
        if (!(node instanceof List)) {
            return node; // número, texto, booleano ou null
        }
        List<Object> e = list(node);
        switch ((String) e.get(0)) {
            case "$": {
                String name = (String) e.get(1);
                return vars.containsKey(name) ? vars.get(name) : state.get(name);
            }
            case "opt":
                return eval(e.get(on((String) e.get(1), e.get(2)) ? 3 : 4));
            case "if":
                return eval(e.get(bool(e.get(1)) ? 2 : 3));
            case "and":
                for (Object x : e.subList(1, e.size())) {
                    if (!bool(x)) {
                        return false;
                    }
                }
                return true;
            case "or":
                for (Object x : e.subList(1, e.size())) {
                    if (bool(x)) {
                        return true;
                    }
                }
                return false;
            case "filter", "each", "any", "all", "sum", "count", "find":
                return loop(e);
            case "sort":
                return sort(e);
            case "sort~": { // mutante: ordem invertida
                List<Object> out = sort(e);
                java.util.Collections.reverse(out);
                return out;
            }
            default:
        }
        List<Object> a = new ArrayList<>();
        for (Object x : e.subList(1, e.size())) {
            a.add(eval(x));
        }
        Object x = a.isEmpty() ? null : a.get(0);
        Object y = a.size() > 1 ? a.get(1) : null;
        return switch ((String) e.get(0)) {
            case "not" -> !(Boolean) x;
            case "=" -> x == null ? y == null : x.equals(y);
            case "!=" -> x == null ? y != null : !x.equals(y);
            case "<" -> compare(x, y) < 0;
            case "<=" -> compare(x, y) <= 0;
            case ">" -> compare(x, y) > 0;
            case ">=" -> compare(x, y) >= 0;
            case "+" -> (Long) x + (Long) y;
            case "-" -> (Long) x - (Long) y;
            case "*" -> (Long) x * (Long) y;
            case "div" -> Math.floorDiv((Long) x, (Long) y);
            case "mod" -> Math.floorMod((Long) x, (Long) y);
            case "min" -> compare(x, y) <= 0 ? x : y;
            case "max" -> compare(x, y) >= 0 ? x : y;
            case "list" -> a;
            case "map" -> {
                Map<String, Object> m = new LinkedHashMap<>();
                for (int i = 0; i < a.size(); i += 2) {
                    m.put((String) a.get(i), a.get(i + 1));
                }
                yield m;
            }
            case "get" -> x == null ? null : map(x).get((String) y);
            case "has" -> map(x).containsKey((String) y);
            case "nth" -> (Long) y >= 0 && (Long) y < list(x).size() ? list(x).get(((Long) y).intValue()) : null;
            case "len" -> (long) (x instanceof String s ? s.length() : x instanceof List<?> l ? l.size() : map(x).size());
            case "trim" -> trim((String) x);
            case "lower" -> ((String) x).toLowerCase(java.util.Locale.ROOT);
            case "starts" -> ((String) x).startsWith((String) y);
            case "str" -> String.valueOf(x);
            case "concat" -> {
                if (x instanceof String) {
                    yield (String) x + y;
                }
                List<Object> joined = new ArrayList<>(list(x));
                joined.addAll(list(y));
                yield joined;
            }
            case "int?" -> x instanceof Long;
            case "blank" -> !(x instanceof String s) || trim(s).isEmpty();
            case "in" -> list(y).contains(x);
            case "keys" -> new ArrayList<Object>(new TreeSet<>(map(x).keySet()));
            case "keys~" -> { // mutante: ordem invertida
                List<Object> keys = new ArrayList<>(new TreeSet<>(map(x).keySet()));
                java.util.Collections.reverse(keys);
                yield keys;
            }
            case "slice" -> {
                int size = list(x).size();
                int from = (int) Math.max(0, Math.min(size, (Long) y));
                int to = (int) Math.max(from, Math.min(size, (Long) a.get(2)));
                yield new ArrayList<>(list(x).subList(from, to));
            }
            case "copy" -> copy(x);
            case "without" -> {
                Map<String, Object> m = map(copy(x));
                m.remove((String) y);
                yield m;
            }
            default -> throw new IllegalStateException("função " + e.get(0));
        };
    }

    /** (filter v lista expr) e parentes. A variável do laço volta ao valor de antes. */
    private Object loop(List<Object> e) {
        String kind = (String) e.get(0);
        String name = (String) e.get(1);
        boolean had = vars.containsKey(name);
        Object saved = vars.get(name);
        List<Object> out = new ArrayList<>();
        long number = 0;
        Object result = null;
        boolean stop = false;
        for (Object item : list(eval(e.get(2)))) {
            vars.put(name, item);
            Object value = eval(e.get(3));
            if (kind.equals("each")) {
                out.add(value);
            } else if (kind.equals("sum")) {
                number += (Long) value;
            } else if (kind.equals("all")) {
                stop = !(Boolean) value;
            } else if ((Boolean) value) {
                out.add(item);
                stop = kind.equals("any") || kind.equals("find");
            }
            if (stop) {
                break;
            }
        }
        if (had) {
            vars.put(name, saved);
        } else {
            vars.remove(name);
        }
        return switch (kind) {
            case "sum" -> number;
            case "count" -> (long) out.size();
            case "any" -> stop;
            case "all" -> !stop;
            case "find" -> out.isEmpty() ? null : out.get(0);
            default -> out;
        };
    }

    /** (sort v lista chave1 chave2...): estável e crescente; para decrescente, use (- 0 x). */
    private List<Object> sort(List<Object> e) {
        String name = (String) e.get(1);
        boolean had = vars.containsKey(name);
        Object saved = vars.get(name);
        List<List<Object>> rows = new ArrayList<>();
        for (Object item : list(eval(e.get(2)))) {
            vars.put(name, item);
            List<Object> row = new ArrayList<>();
            row.add(item);
            for (Object key : e.subList(3, e.size())) {
                row.add(eval(key));
            }
            rows.add(row);
        }
        if (had) {
            vars.put(name, saved);
        } else {
            vars.remove(name);
        }
        rows.sort((p, q) -> {
            int c = 0;
            for (int i = 1; i < p.size() && c == 0; i++) {
                c = compare(p.get(i), q.get(i));
            }
            return c;
        });
        List<Object> out = new ArrayList<>();
        rows.forEach(row -> out.add(row.get(0)));
        return out;
    }

    private boolean bool(Object node) {
        return (Boolean) eval(node);
    }

    private static int compare(Object x, Object y) {
        return x instanceof String s ? s.compareTo((String) y) : Long.compare((Long) x, (Long) y);
    }

    private static String trim(String s) {
        int from = 0;
        int to = s.length();
        while (from < to && " \t\r\n".indexOf(s.charAt(from)) >= 0) {
            from++;
        }
        while (to > from && " \t\r\n".indexOf(s.charAt(to - 1)) >= 0) {
            to--;
        }
        return s.substring(from, to);
    }

    static Object copy(Object value) {
        if (value instanceof Map) {
            Map<String, Object> out = new LinkedHashMap<>();
            map(value).forEach((k, v) -> out.put(k, copy(v)));
            return out;
        }
        if (value instanceof List) {
            List<Object> out = new ArrayList<>();
            list(value).forEach(v -> out.add(copy(v)));
            return out;
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object value) {
        return (List<Object>) value;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return (Map<String, Object>) value;
    }
}
