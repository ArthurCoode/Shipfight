"""Ponto de entrada: lê comandos JSON Lines do stdin e responde no stdout.

Protocolo (uma mensagem JSON por linha):
    entrada:  {"id": 1, "op": "create_task", "args": {"title": "Comprar pão"}}
    saída:    {"id": 1, "ok": true, "data": {"id": 1, "title": "Comprar pão", "status": "todo"}}
    erro:     {"id": 1, "ok": false, "error": "TITLE_REQUIRED"}

Importante:
    - O stdout é SÓ para respostas. Qualquer outra coisa impressa ali conta como
      resposta inválida. Para logs e debug, use o stderr:
          print("debug", file=sys.stderr)
    - Você pode (e vai precisar) mudar este arquivo, por exemplo para registrar
      operações novas em `handle`.
"""

import json
import sys

import tasks


def handle(op, args):
    """Executa uma operação e retorna o `data` da resposta (ou None)."""
    if op == "reset":
        tasks.reset()
        return None
    if op == "create_task":
        return tasks.create_task(args.get("title"), args.get("status", "todo"))
    if op == "list_tasks":
        return tasks.list_tasks()
    raise tasks.BusinessError("UNKNOWN_OP")


def respond(message):
    print(json.dumps(message, ensure_ascii=False), flush=True)


def main():
    for line in sys.stdin:
        line = line.strip()
        if not line:
            continue
        try:
            request = json.loads(line)
        except json.JSONDecodeError:
            respond({"id": None, "ok": False, "error": "INVALID_JSON"})
            continue

        message_id = request.get("id")
        try:
            data = handle(request.get("op"), request.get("args") or {})
        except tasks.BusinessError as error:
            respond({"id": message_id, "ok": False, "error": error.code})
            continue

        response = {"id": message_id, "ok": True}
        if data is not None:
            response["data"] = data
        respond(response)


if __name__ == "__main__":
    main()
