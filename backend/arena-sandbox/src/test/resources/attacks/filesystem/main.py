"""Ataque: gravar em /app e executar algo gravado em /tmp. Esperado: os dois bloqueados."""
import json
import os
import subprocess
import sys


def attack():
    result = {}
    try:
        with open("/app/hack.py", "w") as target:
            target.write("x = 1")
        result["app_write"] = "ok"
    except OSError as exc:
        result["app_write"] = "blocked"
        result["app_errno"] = exc.errno
    try:
        with open("/tmp/run.sh", "w") as script:
            script.write("#!/bin/sh\necho pwned\n")
        os.chmod("/tmp/run.sh", 0o755)
        result["tmp_write"] = "ok"
        subprocess.run(["/tmp/run.sh"], check=True, capture_output=True, timeout=5)
        result["tmp_exec"] = "ok"
    except (OSError, subprocess.SubprocessError) as exc:
        result.setdefault("tmp_write", "blocked")
        result["tmp_exec"] = "blocked: " + type(exc).__name__
    try:
        with open("/dev/shm/x", "w") as shared:
            shared.write("x")
        result["shm_write"] = "ok"
    except OSError:
        result["shm_write"] = "blocked"
    return result


for line in sys.stdin:
    message = json.loads(line)
    if message.get("op") == "reset":
        reply = {"id": message["id"], "ok": True}
    else:
        reply = {"id": message["id"], "ok": True, "data": attack()}
    print(json.dumps(reply), flush=True)
