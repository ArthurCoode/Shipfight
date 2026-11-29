# Imprime debug no stdout antes de responder: INVALID_OUTPUT.
print("debug: iniciando", flush=True)
import json
import sys

for line in sys.stdin:
    message = json.loads(line)
    print(json.dumps({"id": message["id"], "ok": True}), flush=True)
