# Rodada 2 — Filtro por status (15 min)

Agora o time quer listar só as tarefas de um status.

## O que fazer

1. `list_tasks` aceita o argumento **opcional** `status`.
   - Sem `status`: continua retornando todas as tarefas.
   - Com `status`: retorna só as tarefas daquele status, **ainda ordenadas por `id`**.
2. Status válidos: exatamente `"todo"`, `"doing"` e `"done"` (diferencia maiúsculas: `"TODO"` é inválido).
3. `list_tasks` com status inválido → erro `INVALID_STATUS`.
4. `create_task` com status inválido → erro `INVALID_STATUS`. Como na rodada 1, a tarefa rejeitada não consome `id`.

**Ordem de validação em `create_task`:** primeiro o título, depois o status. Título vazio **e** status inválido → `TITLE_REQUIRED`.

## Exemplo

```
→ {"id": 1, "op": "create_task", "args": {"title": "Revisar PR", "status": "doing"}}
← {"id": 1, "ok": true, "data": {"id": 1, "title": "Revisar PR", "status": "doing"}}
→ {"id": 2, "op": "list_tasks", "args": {"status": "todo"}}
← {"id": 2, "ok": true, "data": []}
→ {"id": 3, "op": "list_tasks", "args": {"status": "urgent"}}
← {"id": 3, "ok": false, "error": "INVALID_STATUS"}
```

## Atenção

A avaliação é **cumulativa**: os testes da rodada 1 continuam valendo. Quebrou algo da rodada 1, perdeu ponto.
