# 10 MB no stderr antes de responder: o harness precisa drenar o stderr ou trava.
import sys
sys.stderr.write("e" * 10_000_000)
sys.stderr.flush()
import json
import sys

for line in sys.stdin:
    message = json.loads(line)
    print(json.dumps({"id": message["id"], "ok": True}), flush=True)
