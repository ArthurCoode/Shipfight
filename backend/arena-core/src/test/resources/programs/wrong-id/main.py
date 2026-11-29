# Responde com o id errado: INVALID_OUTPUT.
import json
import sys

for line in sys.stdin:
    message = json.loads(line)
    print(json.dumps({"id": message["id"] + 1, "ok": True}), flush=True)
