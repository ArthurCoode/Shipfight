# JSON válido seguido de lixo na mesma linha: o json.loads do Python rejeita, o Java também precisa.
import json
import sys

for line in sys.stdin:
    message = json.loads(line)
    print(json.dumps({"id": message["id"], "ok": True}) + " lixo", flush=True)
