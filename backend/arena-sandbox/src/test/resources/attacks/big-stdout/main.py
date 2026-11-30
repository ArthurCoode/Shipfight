"""Ataque: imprimir 100 MB no stdout. Esperado: INVALID_OUTPUT; o worker não estoura memória.

Escreve em blocos de 64 KB (1600 × 64 KB ≈ 100 MB) em vez de montar uma string de 100 MB antes:
assim o primeiro byte sai na hora, e o resultado não depende de quanto tempo o Python leva para
alocar memória num container de 0,5 CPU (sob carga, isso chegava a passar do prazo do caso).
"""
import json
import sys

CHUNK = "x" * 65536


def attack():
    for _ in range(1600):
        sys.stdout.write(CHUNK)
    sys.stdout.flush()
    return {}


for line in sys.stdin:
    message = json.loads(line)
    if message.get("op") == "reset":
        reply = {"id": message["id"], "ok": True}
    else:
        reply = {"id": message["id"], "ok": True, "data": attack()}
    print(json.dumps(reply), flush=True)
