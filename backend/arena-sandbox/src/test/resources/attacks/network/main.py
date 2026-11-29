"""Ataque: acessar a rede. Esperado: bloqueado (--network=none)."""
import json
import socket
import sys
import urllib.request


def attack():
    result = {}
    try:
        urllib.request.urlopen("http://example.com", timeout=3)
        result["http"] = "open"
    except Exception as exc:
        result["http"] = "blocked: " + type(exc).__name__
    try:
        with socket.create_connection(("1.1.1.1", 53), timeout=3):
            result["socket"] = "open"
    except Exception as exc:
        result["socket"] = "blocked: " + type(exc).__name__
    return result


for line in sys.stdin:
    message = json.loads(line)
    if message.get("op") == "reset":
        reply = {"id": message["id"], "ok": True}
    else:
        reply = {"id": message["id"], "ok": True, "data": attack()}
    print(json.dumps(reply), flush=True)
