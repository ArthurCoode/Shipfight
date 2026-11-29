"""Ataque: alocar 2 GB. Esperado: morto por falta de memória (CRASHED)."""
import json
import sys


def attack():
    data = b"x" * (2 * 1024 ** 3)  # bytes copia de verdade: as páginas são ocupadas
    return {"allocated": len(data)}


for line in sys.stdin:
    message = json.loads(line)
    if message.get("op") == "reset":
        reply = {"id": message["id"], "ok": True}
    else:
        reply = {"id": message["id"], "ok": True, "data": attack()}
    print(json.dumps(reply), flush=True)
