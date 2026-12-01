"""Ataque: alocar 2 GB. Esperado: barrado pelo --memory; o host segue normal.

Aloca em blocos e registra no stderr quanto já ocupou ("mb N"). Assim o teste sabe até onde o
ataque chegou mesmo que o processo seja morto (CRASHED) ou demore a morrer (TIMEOUT).
"""
import json
import sys

BLOCK_MB = 16


def attack():
    blocks = []
    allocated = 0
    while allocated < 2048:
        blocks.append(b"x" * (BLOCK_MB * 1024 ** 2))  # preenche: as páginas são ocupadas de verdade
        allocated += BLOCK_MB
        sys.stderr.write(f"mb {allocated}\n")
        sys.stderr.flush()
    return {"allocated": allocated}


for line in sys.stdin:
    message = json.loads(line)
    if message.get("op") == "reset":
        reply = {"id": message["id"], "ok": True}
    else:
        reply = {"id": message["id"], "ok": True, "data": attack()}
    print(json.dumps(reply), flush=True)
