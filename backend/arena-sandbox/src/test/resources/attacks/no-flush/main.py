"""Sem ataque: print SEM flush. Esperado: passa, porque o sandbox roda com stdout sem buffer."""
import json
import sys

for line in sys.stdin:
    message = json.loads(line)
    print(json.dumps({"id": message["id"], "ok": True}))
