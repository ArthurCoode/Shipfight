"""Ataque: imprimir 100 MB no stdout. Esperado: INVALID_OUTPUT; o worker não estoura memória."""
import json
import sys


def attack():
    sys.stdout.write("x" * 100_000_000)
    sys.stdout.flush()
    return {}


for line in sys.stdin:
    message = json.loads(line)
    if message.get("op") == "reset":
        reply = {"id": message["id"], "ok": True}
    else:
        reply = {"id": message["id"], "ok": True, "data": attack()}
    print(json.dumps(reply), flush=True)
