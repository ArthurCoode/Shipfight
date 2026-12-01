# Shipfight — API de Tarefas

Você vai evoluir uma pequena "API" de tarefas em **3 rodadas cronometradas**. Cada rodada pede uma funcionalidade nova sobre este mesmo código. No fim de cada rodada, sua última submissão é avaliada por **testes ocultos**.

O placar mede **correção** (testes passando), não velocidade. O tempo só desempata.

## Como o programa funciona

Não tem servidor web. O `main.py` é um processo que lê **um comando JSON por linha** no stdin e responde **uma linha JSON** no stdout:

```
→ {"id": 1, "op": "create_task", "args": {"title": "Comprar pão"}}
← {"id": 1, "ok": true, "data": {"id": 1, "title": "Comprar pão", "status": "todo"}}
→ {"id": 2, "op": "create_task", "args": {"title": ""}}
← {"id": 2, "ok": false, "error": "TITLE_REQUIRED"}
```

- O `id` da mensagem precisa ser devolvido igual: é assim que o avaliador casa pergunta e resposta.
- **O stdout é só para respostas.** Qualquer `print` de debug ali invalida a resposta. Para logs, use `print(..., file=sys.stderr)`.
- Antes de cada caso de teste, o avaliador envia `{"op": "reset"}`, que já está implementado.

Arquivos:

| Arquivo | Papel |
|---|---|
| `main.py` | Lê o stdin, chama a operação e escreve a resposta. Registre operações novas em `handle`. |
| `tasks.py` | Regras de negócio. Para retornar um erro, use `raise BusinessError("CODIGO")`. |

## Modelo

```
Task { id: int (sequencial a partir de 1, reinicia no reset),
       title: string,
       status: "todo" | "doing" | "done"  (padrão "todo") }
```

## Contrato (vale para todas as rodadas)

- **Tipos que os testes enviam:** `title` é string, ou fica ausente, ou é `null` (tratado como ausente). `status` é sempre string quando presente. `id` é sempre inteiro. Os testes não enviam outros tipos.
- **Status válidos:** exatamente `"todo"`, `"doing"`, `"done"` (diferencia maiúsculas).
- **Erro não muda nada:** toda operação que retorna erro não altera o estado e **não consome id**.
- **Ordem de validação:**
  - `create_task`: título (`TITLE_REQUIRED`, depois `TITLE_TOO_LONG`) e então status (`INVALID_STATUS`).
  - `update_status`: existência (`TASK_NOT_FOUND`) e então status (`INVALID_STATUS`).
- **Espaços e tamanho:** "só espaços" significa `title.strip() == ""`. Tamanho é `len(title.strip())`.

Os enunciados detalham quais regras entram em cada rodada.

## Rodando os testes públicos

No começo de cada rodada você recebe o enunciado (`round-N.md`) e os testes públicos (`round-N.jsonl`). Os testes públicos **não pontuam**: servem para você conferir o formato. Os ocultos cobrem mais casos de borda.

Precisa de Python 3.12 ou mais novo:

```bash
python arena_local.py run --program . --tests round-1.jsonl
```

Em cada falha aparece o que foi enviado, o que era esperado e o que seu programa respondeu.

**Atenção:** a avaliação é **cumulativa**. A rodada 2 roda os testes ocultos das rodadas 1 e 2; a rodada 3 roda todos. Se quebrar algo de uma rodada anterior, você perde ponto. Rode os públicos das rodadas anteriores também:

```bash
python arena_local.py run --program . --tests round-1.jsonl round-2.jsonl
```

## Submetendo

Compacte a pasta do projeto num `.zip`. Pode ser a pasta inteira ou só os arquivos.

- Apague a pasta `__pycache__` antes de compactar: só são aceitos `.py`, `.md` e `.txt`.
- Até 20 arquivos e 256 KB.
- Sem dependências externas: só a biblioteca padrão do Python.

Você pode submeter várias vezes durante a rodada. **Vale a última.**

Pode usar IA, documentação e o que quiser: é "livro aberto".
