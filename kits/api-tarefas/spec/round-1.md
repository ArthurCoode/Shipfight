# Rodada 1 — Validação (15 min)

Hoje `create_task` aceita qualquer coisa como título, inclusive nada.

## O que fazer

`create_task` deve **rejeitar** o título quando ele estiver:

- ausente (ou `null`);
- vazio (`""`);
- só com espaços em branco (`"   "`, `"\t\n"` etc.).

Nesses casos, responda com o erro `TITLE_REQUIRED`:

```json
{"id": 3, "ok": false, "error": "TITLE_REQUIRED"}
```

**Tarefas rejeitadas não consomem `id`.** Se a primeira criação falhar, a próxima criação válida ainda recebe `id` 1.

## Exemplo

```
→ {"id": 1, "op": "create_task", "args": {"title": "   "}}
← {"id": 1, "ok": false, "error": "TITLE_REQUIRED"}
→ {"id": 2, "op": "create_task", "args": {"title": "Comprar pão"}}
← {"id": 2, "ok": true, "data": {"id": 1, "title": "Comprar pão", "status": "todo"}}
```

## Dica

"Só espaços" segue o `str.strip()` do Python: se `title.strip()` for vazio, o título é inválido. Releia o **Contrato** no `README.md`.
