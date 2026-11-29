"""Regras de negócio das tarefas.

É aqui que você vai trabalhar na maior parte das rodadas. O estado fica em memória
e é zerado pelo comando `reset`, que o avaliador envia antes de cada caso de teste.
"""


class BusinessError(Exception):
    """Erro de regra de negócio.

    O main.py converte em {"ok": false, "error": "<code>"}. Exemplo:
        raise BusinessError("TITLE_REQUIRED")
    """

    def __init__(self, code):
        super().__init__(code)
        self.code = code


_tasks = []
_next_id = 1


def reset():
    """Apaga todas as tarefas e reinicia a sequência de ids em 1."""
    global _tasks, _next_id
    _tasks = []
    _next_id = 1


def create_task(title, status="todo"):
    """Cria uma tarefa e a retorna. (Ainda sem nenhuma validação.)"""
    global _next_id
    task = {"id": _next_id, "title": title, "status": status}
    _tasks.append(task)
    _next_id += 1
    return dict(task)


def list_tasks():
    """Retorna todas as tarefas, ordenadas por id."""
    return [dict(task) for task in sorted(_tasks, key=lambda task: task["id"])]
