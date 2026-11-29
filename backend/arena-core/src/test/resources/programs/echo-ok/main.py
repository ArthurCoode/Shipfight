# Responde ok a tudo: base para os testes do harness.
import json
import sys

for line in sys.stdin:
    message = json.loads(line)
    print(json.dumps({"id": message["id"], "ok": True}), flush=True)
