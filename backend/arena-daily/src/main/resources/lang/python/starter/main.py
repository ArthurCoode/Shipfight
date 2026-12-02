"""Lê um comando JSON por linha e responde uma linha JSON. Você não precisa mudar este arquivo."""
import json
import sys

import solution

for line in sys.stdin:
    if not line.strip():
        continue
    message = json.loads(line)
    reply = {"id": message.get("id"), "ok": True}
    try:
        if message["op"] == "reset":
            solution.reset()
        else:
            reply["data"] = solution.handle(message["op"], message.get("args") or {})
    except solution.BusinessError as error:
        reply = {"id": message.get("id"), "ok": False, "error": error.code}
    print(json.dumps(reply, ensure_ascii=False), flush=True)
