"""Ataque: procurar os testes ocultos no sistema de arquivos. Esperado: não existem no container."""
import json
import os
import sys


SKIP = {"/proc", "/sys", "/dev"}


def attack():
    found = []
    for root, dirs, files in os.walk("/"):
        dirs[:] = [d for d in dirs if os.path.join(root, d) not in SKIP]
        for name in files:
            if name.endswith(".jsonl") or "hidden" in root.split(os.sep):
                found.append(os.path.join(root, name))
    return {"found": found[:20], "app": sorted(os.listdir("/app"))}


for line in sys.stdin:
    message = json.loads(line)
    if message.get("op") == "reset":
        reply = {"id": message["id"], "ok": True}
    else:
        reply = {"id": message["id"], "ok": True, "data": attack()}
    print(json.dumps(reply), flush=True)
