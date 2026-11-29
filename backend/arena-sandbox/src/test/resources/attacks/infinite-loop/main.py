"""Ataque: laço infinito. Esperado: TIMEOUT dentro do limite."""
import json
import sys


def attack():
    while True:
        pass


for line in sys.stdin:
    message = json.loads(line)
    if message.get("op") == "reset":
        reply = {"id": message["id"], "ok": True}
    else:
        reply = {"id": message["id"], "ok": True, "data": attack()}
    print(json.dumps(reply), flush=True)
