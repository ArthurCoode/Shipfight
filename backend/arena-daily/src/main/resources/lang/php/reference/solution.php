<?php
declare(strict_types=1);

class BusinessError extends Exception
{
}

// Objetos, e não arrays: no PHP um array é copiado a cada atribuição.
final class M { public function __construct(public array $a = []) {} }
final class L { public function __construct(public array $a = []) {} }
final class Ret extends Exception { public mixed $value = null; }

final class Engine
{
    private array $program;
    private array $state = [];
    private array $env = [];

    public function __construct(string $json)
    {
        $this->program = json_decode($json, true, 512, JSON_THROW_ON_ERROR);
        $this->reset();
    }

    public function reset(): void
    {
        $this->state = [];
        $this->env = [];
        foreach ($this->program['state'] as [$name, $value]) {
            $this->state[$name] = $this->ev($value);
        }
    }

    public function call(string $op, object $args): mixed
    {
        $found = null;
        foreach ($this->program['ops'] as $o) {
            if ($o['name'] === $op) {
                $found = $o;
            }
        }
        if ($found === null) {
            throw new BusinessError('UNKNOWN_OP');
        }
        $before = array_map(fn($v) => self::copy($v), $this->state);
        $this->env = [];
        foreach ($found['args'] as $name) {
            $this->env[$name] = self::load($args->{$name} ?? null);
        }
        try {
            $this->block($found['body']);
        } catch (Ret $r) {
            return self::dump($r->value);
        } catch (BusinessError $e) {
            $this->state = $before;
            throw $e;
        }
        return null;
    }

    private static function load(mixed $v): mixed
    {
        if (is_array($v)) {
            return new L(array_map(fn($x) => self::load($x), $v));
        }
        if (is_object($v)) {
            return new M(array_map(fn($x) => self::load($x), get_object_vars($v)));
        }
        return $v;
    }

    private static function dump(mixed $v): mixed
    {
        if ($v instanceof L) {
            return array_map(fn($x) => self::dump($x), array_values($v->a));
        }
        return $v instanceof M ? (object) array_map(fn($x) => self::dump($x), $v->a) : $v;
    }

    private static function copy(mixed $v): mixed
    {
        if ($v instanceof L) {
            return new L(array_map(fn($x) => self::copy($x), $v->a));
        }
        return $v instanceof M ? new M(array_map(fn($x) => self::copy($x), $v->a)) : $v;
    }

    private function block(array $statements): void
    {
        foreach ($statements as $s) {
            $this->ex($s);
        }
    }

    private function ex(array $s): void
    {
        switch ($s[0]) {
            case 'let': $this->env[$s[1]] = $this->ev($s[2]); break;
            case 'set': $this->state[$s[1]] = $this->ev($s[2]); break;
            case 'put': $m = $this->ev($s[1]); $k = $this->ev($s[2]); $m->a[$k] = $this->ev($s[3]); break;
            case 'del': $m = $this->ev($s[1]); unset($m->a[$this->ev($s[2])]); break;
            case 'push': $l = $this->ev($s[1]); $l->a[] = $this->ev($s[2]); break;
            case 'when':
                if ($this->ev($s[1])) {
                    $this->block(array_slice($s, 2));
                }
                break;
            case 'for':
                foreach ($this->ev($s[2])->a as $item) {
                    $this->env[$s[1]] = $item;
                    $this->block(array_slice($s, 3));
                }
                break;
            case 'rule': $this->block(array_slice($s, 3)); break;
            case 'return': $r = new Ret(); $r->value = $this->ev($s[1]); throw $r;
            case 'fail': throw new BusinessError($s[1]);
            default: throw new LogicException($s[0]);
        }
    }

    private function scoped(string $name, array $items, callable $fn): array
    {
        $had = array_key_exists($name, $this->env);
        $saved = $this->env[$name] ?? null;
        $out = [];
        foreach ($items as $item) {
            $this->env[$name] = $item;
            $out[] = [$item, $fn()];
        }
        if ($had) {
            $this->env[$name] = $saved;
        } else {
            unset($this->env[$name]);
        }
        return $out;
    }

    /** strcmp, e não <=>: no PHP "10" <=> "9" compararia como números. */
    private static function cmp(mixed $a, mixed $b): int
    {
        return is_string($a) ? strcmp($a, $b) <=> 0 : $a <=> $b;
    }

    private function ev(mixed $n): mixed
    {
        if (!is_array($n)) {
            return $n;
        }
        $h = $n[0];
        switch ($h) {
            case '$': return array_key_exists($n[1], $this->env) ? $this->env[$n[1]] : ($this->state[$n[1]] ?? null);
            case 'opt': return $this->ev($n[3]);
            case 'if': return $this->ev($this->ev($n[1]) ? $n[2] : $n[3]);
            case 'and':
                foreach (array_slice($n, 1) as $x) {
                    if (!$this->ev($x)) {
                        return false;
                    }
                }
                return true;
            case 'or':
                foreach (array_slice($n, 1) as $x) {
                    if ($this->ev($x)) {
                        return true;
                    }
                }
                return false;
            case 'filter': case 'each': case 'any': case 'all': case 'sum': case 'count': case 'find':
                $rows = $this->scoped($n[1], $this->ev($n[2])->a, fn() => $this->ev($n[3]));
                $values = array_column($rows, 1);
                if ($h === 'each') {
                    return new L($values);
                }
                if ($h === 'sum') {
                    return array_sum($values);
                }
                if ($h === 'all') {
                    return !in_array(false, $values, true);
                }
                $hits = array_column(array_values(array_filter($rows, fn($r) => $r[1])), 0);
                return match ($h) { 'filter' => new L($hits), 'any' => count($hits) > 0, 'count' => count($hits), 'find' => $hits[0] ?? null };
            case 'sort':
                $keys = array_slice($n, 3);
                $rows = $this->scoped($n[1], $this->ev($n[2])->a, fn() => array_map(fn($k) => $this->ev($k), $keys));
                usort($rows, function ($p, $q) {
                    foreach ($p[1] as $i => $v) {
                        if ($c = self::cmp($v, $q[1][$i])) {
                            return $c;
                        }
                    }
                    return 0;
                });
                return new L(array_column($rows, 0));
        }
        $a = array_map(fn($x) => $this->ev($x), array_slice($n, 1));
        $x = $a[0] ?? null;
        $y = $a[1] ?? null;
        $blank = " \t\r\n";
        switch ($h) {
            case 'not': return !$x;
            case '=': return $x === $y;
            case '!=': return $x !== $y;
            case '<': return self::cmp($x, $y) < 0;
            case '<=': return self::cmp($x, $y) <= 0;
            case '>': return self::cmp($x, $y) > 0;
            case '>=': return self::cmp($x, $y) >= 0;
            case '+': return $x + $y;
            case '-': return $x - $y;
            case '*': return $x * $y;
            case 'div': return intdiv($x - (($x % $y + $y) % $y), $y);
            case 'mod': return ($x % $y + $y) % $y;
            case 'min': return self::cmp($x, $y) <= 0 ? $x : $y;
            case 'max': return self::cmp($x, $y) >= 0 ? $x : $y;
            case 'list': return new L($a);
            case 'map':
                $m = new M();
                for ($i = 0; $i < count($a); $i += 2) {
                    $m->a[$a[$i]] = $a[$i + 1];
                }
                return $m;
            case 'get': return $x === null ? null : ($x->a[$y] ?? null);
            case 'has': return array_key_exists($y, $x->a);
            case 'nth': return $x->a[$y] ?? null;
            case 'len': return is_string($x) ? strlen($x) : count($x->a);
            case 'trim': return trim($x, $blank);
            case 'lower': return strtolower($x);
            case 'starts': return str_starts_with($x, $y);
            case 'str': return (string) $x;
            case 'concat': return is_string($x) ? $x . $y : new L([...$x->a, ...$y->a]);
            case 'int?': return is_int($x);
            case 'blank': return !is_string($x) || trim($x, $blank) === '';
            case 'in': return in_array($x, $y->a, true);
            case 'keys':
                $k = array_map(strval(...), array_keys($x->a));
                usort($k, strcmp(...));
                return new L($k);
            case 'slice':
                $size = count($x->a);
                $from = max(0, min($size, $y));
                return new L(array_slice($x->a, $from, max($from, max(0, min($size, $a[2]))) - $from));
            case 'copy': return self::copy($x);
            case 'without': $m = self::copy($x); unset($m->a[$y]); return $m;
        }
        throw new LogicException($h);
    }
}

$engine = new Engine(__PROGRAM__);

function reset_state(): void
{
    global $engine;
    $engine->reset();
}

function handle(string $op, object $args): mixed
{
    global $engine;
    return $engine->call($op, $args);
}
