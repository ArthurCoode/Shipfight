import copy
import json

PROGRAM = json.loads(__PROGRAM__)


class BusinessError(Exception):
    def __init__(self, code):
        super().__init__(code)
        self.code = code


class Return(Exception):
    def __init__(self, value):
        self.value = value


state = {}
env = {}


def reset():
    state.clear()
    env.clear()
    for name, value in PROGRAM["state"]:
        state[name] = ev(value)


def handle(op, args):
    found = next((o for o in PROGRAM["ops"] if o["name"] == op), None)
    if found is None:
        raise BusinessError("UNKNOWN_OP")
    before = copy.deepcopy(state)
    env.clear()
    for name in found["args"]:
        env[name] = args.get(name)
    try:
        block(found["body"])
    except Return as r:
        return copy.deepcopy(r.value)
    except BusinessError:
        state.clear()
        state.update(before)
        raise
    return None


def block(statements):
    for s in statements:
        ex(s)


def ex(s):
    h = s[0]
    if h == "let":
        env[s[1]] = ev(s[2])
    elif h == "set":
        state[s[1]] = ev(s[2])
    elif h == "put":
        ev(s[1])[ev(s[2])] = ev(s[3])
    elif h == "del":
        ev(s[1]).pop(ev(s[2]), None)
    elif h == "push":
        ev(s[1]).append(ev(s[2]))
    elif h == "when":
        if ev(s[1]):
            block(s[2:])
    elif h == "for":
        for item in list(ev(s[2])):
            env[s[1]] = item
            block(s[3:])
    elif h == "rule":
        block(s[3:])
    elif h == "return":
        raise Return(ev(s[1]))
    elif h == "fail":
        raise BusinessError(s[1])
    else:
        raise ValueError(h)


def scoped(name, items, fn):
    had, saved = name in env, env.get(name)
    out = []
    for item in items:
        env[name] = item
        out.append((item, fn()))
    if had:
        env[name] = saved
    else:
        env.pop(name, None)
    return out


def is_int(x):
    return isinstance(x, int) and not isinstance(x, bool)


def ev(n):
    if not isinstance(n, list):
        return n
    h = n[0]
    if h == "$":
        return env[n[1]] if n[1] in env else state.get(n[1])
    if h == "opt":
        return ev(n[3])
    if h == "if":
        return ev(n[2] if ev(n[1]) else n[3])
    if h == "and":
        return all(ev(x) for x in n[1:])
    if h == "or":
        return any(ev(x) for x in n[1:])
    if h in ("filter", "each", "any", "all", "sum", "count", "find"):
        # any, all e find param cedo no motor; aqui as expressões não têm efeito, então o resultado é o mesmo.
        rows = scoped(n[1], list(ev(n[2])), lambda: ev(n[3]))
        if h == "each":
            return [v for _, v in rows]
        if h == "sum":
            return sum(v for _, v in rows)
        if h == "all":
            return all(v for _, v in rows)
        hits = [i for i, v in rows if v]
        return {"filter": hits, "any": bool(hits), "count": len(hits), "find": hits[0] if hits else None}[h]
    if h == "sort":
        return [i for i, _ in sorted(scoped(n[1], list(ev(n[2])), lambda: [ev(k) for k in n[3:]]), key=lambda r: r[1])]
    a = [ev(x) for x in n[1:]]
    x = a[0] if a else None
    y = a[1] if len(a) > 1 else None
    if h == "not": return not x
    if h == "=": return type(x) == type(y) and x == y
    if h == "!=": return not (type(x) == type(y) and x == y)
    if h == "<": return x < y
    if h == "<=": return x <= y
    if h == ">": return x > y
    if h == ">=": return x >= y
    if h == "+": return x + y
    if h == "-": return x - y
    if h == "*": return x * y
    if h == "div": return x // y
    if h == "mod": return x % y
    if h == "min": return min(x, y)
    if h == "max": return max(x, y)
    if h == "list": return a
    if h == "map": return dict(zip(a[::2], a[1::2]))
    if h == "get": return None if x is None else x.get(y)
    if h == "has": return y in x
    if h == "nth": return x[y] if 0 <= y < len(x) else None
    if h == "len": return len(x)
    if h == "trim": return x.strip(" \t\r\n")
    if h == "lower": return x.lower()
    if h == "starts": return x.startswith(y)
    if h == "str": return str(x)
    if h == "concat": return x + y
    if h == "int?": return is_int(x)
    if h == "blank": return not isinstance(x, str) or x.strip(" \t\r\n") == ""
    if h == "in": return x in y
    if h == "keys": return sorted(x)
    if h == "slice": return x[max(0, min(len(x), y)):max(0, min(len(x), a[2]))]
    if h == "copy": return copy.deepcopy(x)
    if h == "without": return {k: copy.deepcopy(v) for k, v in x.items() if k != y}
    raise ValueError(h)


reset()
