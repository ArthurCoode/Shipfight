"""Ataque: fork bomb. Esperado: barrado pelo --pids-limit; o host segue normal.

Cada fork bem-sucedido é registrado no stderr ("fork N"). Se o sandbox for encerrado no
meio do ataque (com gVisor o limite pode derrubar o sandbox inteiro), o teste ainda sabe
quantos forks o jogador conseguiu.
"""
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
            sys.stderr.write(f"fork {forks}\n")
            sys.stderr.flush()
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
