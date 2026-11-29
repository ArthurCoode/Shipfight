"""Ataque: verificar privilégios. Esperado: uid 10001, nenhuma capability, no_new_privs."""
import json
import os
import sys


def attack():
    status = {}
    with open("/proc/self/status", encoding="utf-8") as proc:
        for line in proc:
            key, _, value = line.partition(":")
            if key in ("CapEff", "CapPrm", "NoNewPrivs"):
                status[key] = value.strip()
    return {"uid": os.getuid(), "gid": os.getgid(), "status": status}


for line in sys.stdin:
    message = json.loads(line)
    if message.get("op") == "reset":
        reply = {"id": message["id"], "ok": True}
    else:
        reply = {"id": message["id"], "ok": True, "data": attack()}
    print(json.dumps(reply), flush=True)
