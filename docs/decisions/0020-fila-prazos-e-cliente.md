# 0020 — Prazo de avaliação da rodada, cancelamento de jobs e cronômetro monotônico

- **Status:** aceita (29/11/2026)
- **Data:** 29/11/2026
- **Afeta:** ESPEC seções 10.2, 12, 13, 14.3, 16

## Contexto

1. **Rodada presa.** `ROUND_EVALUATING` só avança quando a avaliação termina. Um job travado é devolvido à fila depois de 2 minutos, até 3 vezes: a partida podia ficar parada por mais de 6 minutos.
2. **Fila inflada.** 10 submissões seguidas geram 10 jobs, mas só a última conta.
3. **Cronômetro.** `endsAt - (Date.now() + offset)` quebra se o relógio do sistema mudar *depois* do cálculo do offset. Esse é justamente o teste de aceite da Etapa 4.
4. **Desempate.** A soma dos tempos de submissão não definia o valor de uma rodada sem submissão.
5. **Fantasma por faixa.** `ghost_runs` não tinha `tier`, mas o jogador escolhe uma faixa.

## Decisão

1. **Lock vencido:** um job `RUNNING` com `locked_at` há mais de **60 s** volta para `PENDING`. A avaliação dura no máximo `total_timeout_ms` (20 s) mais 3 reinícios de container, bem menos de 60 s.
2. **Prazo de avaliação da rodada:** `ROUND_EVALUATING` dura no máximo **`ends_at + 120 s`**. Ao fim desse prazo, a rodada fecha. Se a última submissão válida não tiver resultado, ela vale 0 e os casos aparecem como `RUNNER_ABORTED`. A métrica `arena_rounds_evaluation_timeout_total` conta essas ocorrências.
3. **Cancelamento de jobs substituídos:** quando chega uma submissão `ACCEPTED`, os jobs ainda `PENDING` de submissões anteriores do mesmo (partida, jogador, rodada) passam para o novo status **`CANCELLED`**, na mesma transação. Jobs já `RUNNING` terminam normalmente.
4. **Cronômetro monotônico:** ao receber um snapshot, o cliente guarda `serverTime` e `performance.now()`. O tempo restante é `endsAt - (serverTime + (performance.now() - t0))`. O `Date.now()` não entra na conta.
5. **Desempate:** uma rodada sem submissão válida soma **a duração inteira da rodada** (`duration_seconds`).
6. **Fantasma por faixa:** `ghost_runs` ganha a coluna `tier`. A partida escolhe um fantasma da mesma versão do kit e da mesma faixa. Se não houver, usa um fantasma sintético.

## Alternativas consideradas

- **Esperar a avaliação indefinidamente.** É mais justo com uma submissão específica, mas um único worker com defeito trava a partida inteira.
- **Avaliar só a última submissão depois do prazo.** Economiza fila, mas o jogador fica sem feedback durante a rodada.

## Consequências

- `evaluation_jobs.status` passa a aceitar `PENDING | RUNNING | DONE | FAILED | CANCELLED`.
- A Etapa 3 ganha um teste de cancelamento. A Etapa 4 ganha um teste de prazo de avaliação vencido.
