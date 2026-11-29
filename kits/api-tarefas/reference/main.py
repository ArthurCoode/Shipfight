"""Solução de referência do kit "API de Tarefas" (rodadas 1 a 3).

Uso interno: valida o kit (precisa passar em 100% dos testes ocultos) e serve de
base para fantasmas sintéticos. NUNCA é entregue ao jogador.
"""

import json
import sys

VALID_STATUSES = ("todo", "doing", "done")
MAX_TITLE_LENGTH = 120


class BusinessError(Exception):
    def __init__(self, code):
        super().__init__(code)
        self.code = code


class TaskStore:
    def __init__(self):
        self.reset()

    def reset(self):
        self._tasks = {}
        self._next_id = 1

    def create(self, title, status="todo"):
        # Ordem de validação do contrato: título antes de status.
        clean_title = self._validate_title(title)
        self._validate_status(status)
        task = {"id": self._next_id, "title": clean_title, "status": status}
        self._tasks[task["id"]] = task
        self._next_id += 1  # só avança depois de todas as validações (atomicidade)
        return dict(task)

    def list(self, status=None):
        if status is not None:
            self._validate_status(status)
        tasks = sorted(self._tasks.values(), key=lambda task: task["id"])
        return [dict(task) for task in tasks if status is None or task["status"] == status]

    def update_status(self, task_id, status):
        # Ordem de validação do contrato: existência antes de status.
        task = self._tasks.get(task_id)
        if task is None:
            raise BusinessError("TASK_NOT_FOUND")
        self._validate_status(status)
        task["status"] = status
        return dict(task)

    @staticmethod
    def _validate_title(title):
        if not isinstance(title, str) or title.strip() == "":
            raise BusinessError("TITLE_REQUIRED")
        clean_title = title.strip()
        if len(clean_title) > MAX_TITLE_LENGTH:
            raise BusinessError("TITLE_TOO_LONG")
        return clean_title

    @staticmethod
    def _validate_status(status):
        if status not in VALID_STATUSES:
            raise BusinessError("INVALID_STATUS")


store = TaskStore()


def handle(op, args):
    if op == "reset":
        store.reset()
        return None
    if op == "create_task":
        return store.create(args.get("title"), args.get("status", "todo"))
    if op == "list_tasks":
        return store.list(args.get("status"))
    if op == "update_status":
        return store.update_status(args.get("id"), args.get("status"))
    raise BusinessError("UNKNOWN_OP")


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
        except BusinessError as error:
            respond({"id": message_id, "ok": False, "error": error.code})
            continue

        response = {"id": message_id, "ok": True}
        if data is not None:
            response["data"] = data
        respond(response)


if __name__ == "__main__":
    main()
