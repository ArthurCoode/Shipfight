# Rodada 3 — Robustez (20 min)

Última rodada: limpar os dados que chegam e permitir mudar o status de uma tarefa.

## O que fazer

1. **Trim:** o título é salvo **sem os espaços das pontas**. `"  Comprar pão  "` vira `"Comprar pão"`. Espaços internos ficam como estão.
2. **Tamanho:** título com mais de **120 caracteres** (contados depois do trim) → erro `TITLE_TOO_LONG`. Com exatamente 120, é aceito.
3. **Nova operação `update_status`:**
   ```json
   {"id": 5, "op": "update_status", "args": {"id": 1, "status": "done"}}
   ```
   - `id` inexistente → `TASK_NOT_FOUND`;
   - status inválido → `INVALID_STATUS`;
   - sucesso → retorna a tarefa atualizada em `data`.

## Ordem de validação

- `create_task`: título (`TITLE_REQUIRED`, depois `TITLE_TOO_LONG`) e então status (`INVALID_STATUS`).
- `update_status`: existência (`TASK_NOT_FOUND`) e então status (`INVALID_STATUS`).

Qualquer operação que retorna erro **não altera nada** e **não consome `id`**.

## Dicas

- "Caracteres" = `len()` do Python (code points). `"é" * 120` tem 120 caracteres.
- Você vai precisar registrar `update_status` no `main.py`, e não só no `tasks.py`.
- A avaliação é cumulativa: os testes das rodadas 1 e 2 continuam valendo.
