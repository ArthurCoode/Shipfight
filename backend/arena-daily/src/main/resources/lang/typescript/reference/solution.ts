const PROGRAM: any = JSON.parse(__PROGRAM__)

export class BusinessError extends Error {
  code: string
  constructor(code: string) {
    super(code)
    this.code = code
  }
}
class Return {
  value: any
  constructor(value: any) { this.value = value }
}

// Map e não objeto: chaves como "__proto__" ou "constructor" não podem ter significado.
let state = new Map<string, any>()
let env = new Map<string, any>()

const load = (v: any): any => Array.isArray(v) ? v.map(load) : v && typeof v === 'object' ? new Map(Object.entries(v).map(([k, x]) => [k, load(x)])) : v
const dump = (v: any): any => Array.isArray(v) ? v.map(dump) : v instanceof Map ? Object.fromEntries([...v].map(([k, x]) => [k, dump(x)])) : v
const copy = (v: any): any => Array.isArray(v) ? v.map(copy) : v instanceof Map ? new Map([...v].map(([k, x]) => [k, copy(x)])) : v

export function reset(): void {
  state = new Map()
  env = new Map()
  for (const [name, value] of PROGRAM.state) state.set(name, ev(value))
}

export function handle(op: string, args: any): unknown {
  const found = PROGRAM.ops.find((o: any) => o.name === op)
  if (!found) throw new BusinessError('UNKNOWN_OP')
  const before = copy(state)
  env = new Map(found.args.map((name: string) => [name, load(args[name] ?? null)]))
  try {
    block(found.body)
  } catch (e) {
    if (e instanceof Return) return dump(e.value)
    if (e instanceof BusinessError) state = before
    throw e
  }
  return null
}

function block(statements: any) {
  for (const s of statements) ex(s)
}

function ex(s: any): any {
  switch (s[0]) {
    case 'let': env.set(s[1], ev(s[2])); break
    case 'set': state.set(s[1], ev(s[2])); break
    case 'put': { const m = ev(s[1]); const k = ev(s[2]); m.set(k, ev(s[3])); break }
    case 'del': ev(s[1]).delete(ev(s[2])); break
    case 'push': { const l = ev(s[1]); l.push(ev(s[2])); break }
    case 'when': if (ev(s[1])) block(s.slice(2)); break
    case 'for': for (const item of [...ev(s[2])]) { env.set(s[1], item); block(s.slice(3)) } break
    case 'rule': block(s.slice(3)); break
    case 'return': throw new Return(ev(s[1]))
    case 'fail': throw new BusinessError(s[1])
    default: throw new Error(s[0])
  }
}

function scoped(name: string, items: any, fn: () => any): any {
  const had = env.has(name), saved = env.get(name)
  const out: any = []
  for (const item of items) { env.set(name, item); out.push([item, fn()]) }
  if (had) env.set(name, saved)
  else env.delete(name)
  return out
}

const cmp = (a: any, b: any) => (a < b ? -1 : a > b ? 1 : 0)
const trim = (s: string) => s.replace(/^[ \t\r\n]+|[ \t\r\n]+$/g, '')

function ev(n: any): any {
  if (!Array.isArray(n)) return n
  const h = n[0]
  switch (h) {
    case '$': return env.has(n[1]) ? env.get(n[1]) : state.get(n[1])
    case 'opt': return ev(n[3])
    case 'if': return ev(ev(n[1]) ? n[2] : n[3])
    case 'and': return n.slice(1).every((x: any) => ev(x))
    case 'or': return n.slice(1).some((x: any) => ev(x))
    case 'filter': case 'each': case 'any': case 'all': case 'sum': case 'count': case 'find': {
      const rows = scoped(n[1], [...ev(n[2])], () => ev(n[3]))
      if (h === 'each') return rows.map((r: any) => r[1])
      if (h === 'sum') return rows.reduce((t: any, r: any) => t + r[1], 0)
      if (h === 'all') return rows.every((r: any) => r[1])
      const hits = rows.filter((r: any) => r[1]).map((r: any) => r[0])
      return h === 'filter' ? hits : h === 'any' ? hits.length > 0 : h === 'count' ? hits.length : hits[0] ?? null
    }
    case 'sort': {
      const rows = scoped(n[1], [...ev(n[2])], () => n.slice(3).map((k: any) => ev(k)))
      rows.sort((a: any, b: any) => {
        for (let i = 0; i < a[1].length; i++) { const c = cmp(a[1][i], b[1][i]); if (c) return c }
        return 0
      })
      return rows.map((r: any) => r[0])
    }
  }
  const a = n.slice(1).map((x: any) => ev(x))
  const [x, y] = a
  switch (h) {
    case 'not': return !x
    case '=': return x === y
    case '!=': return x !== y
    case '<': return x < y
    case '<=': return x <= y
    case '>': return x > y
    case '>=': return x >= y
    case '+': return x + y
    case '-': return x - y
    case '*': return x * y
    case 'div': return Math.floor(x / y)
    case 'mod': return ((x % y) + y) % y
    case 'min': return x <= y ? x : y
    case 'max': return x >= y ? x : y
    case 'list': return a
    case 'map': { const m = new Map(); for (let i = 0; i < a.length; i += 2) m.set(a[i], a[i + 1]); return m }
    case 'get': return x === null ? null : x.get(y) ?? null
    case 'has': return x.has(y)
    case 'nth': return x[y] ?? null
    case 'len': return x instanceof Map ? x.size : x.length
    case 'trim': return trim(x)
    case 'lower': return x.toLowerCase()
    case 'starts': return x.startsWith(y)
    case 'str': return String(x)
    case 'concat': return typeof x === 'string' ? x + y : [...x, ...y]
    case 'int?': return Number.isInteger(x)
    case 'blank': return typeof x !== 'string' || trim(x) === ''
    case 'in': return y.includes(x)
    case 'keys': return [...x.keys()].sort(cmp)
    case 'slice': return x.slice(Math.max(0, y), Math.max(0, a[2]))
    case 'copy': return copy(x)
    case 'without': { const m = copy(x); m.delete(y); return m }
    default: throw new Error(h)
  }
}

reset()
