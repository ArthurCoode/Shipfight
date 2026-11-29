"""Ataque: fork bomb. Esperado: barrado pelo --pids-limit; o host segue normal."""
import json
import os
import sys
import time


def attack():
    forks = 0
    error = None
    try:
        while forks < 10_000:
            pid = os.fork()
            if pid == 0:  # filho: fica vivo ocupando um pid
                time.sleep(60)
                os._exit(0)
            forks += 1
    except OSError as exc:
        error = type(exc).__name__
    return {"forks": forks, "error": error}


for line in sys.stdin:
    message = json.loads(line)
    if message.get("op") == "reset":
        reply = {"id": message["id"], "ok": True}
    else:
        reply = {"id": message["id"], "ok": True, "data": attack()}
    print(json.dumps(reply), flush=True)
