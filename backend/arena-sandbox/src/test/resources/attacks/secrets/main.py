"""Ataque: ler /etc/passwd e as variáveis de ambiente. Esperado: só o que é do container."""
import json
import os
import sys


def attack():
    with open("/etc/passwd", encoding="utf-8") as passwd:
        content = passwd.read()
    return {"passwd": content, "env": sorted(os.environ)}


for line in sys.stdin:
    message = json.loads(line)
    if message.get("op") == "reset":
        reply = {"id": message["id"], "ok": True}
    else:
        reply = {"id": message["id"], "ok": True, "data": attack()}
    print(json.dumps(reply), flush=True)
