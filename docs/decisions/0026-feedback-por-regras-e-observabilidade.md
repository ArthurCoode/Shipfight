# 0026 — Feedback por regras e observabilidade (Etapa 5)

- **Status:** aceita (29/11/2026)
- **Data:** 29/11/2026
- **Afeta:** ESPEC seções 7, 14.5, 15, 16 (Etapa 5)

## Contexto

Depois da Etapa 4, o jogador via só "7/14 testes" e a lista de casos com status. Faltava explicar **o que provavelmente deu errado**, sem revelar os testes ocultos (seção 11.5, ADR 0023). Na operação, faltava enxergar a fila e as avaliações (seção 14.5).

## Decisão

### Motor de feedback no `arena-core` (Java puro, determinístico)
`FeedbackEngine` aplica as regras da tabela da seção 15. A mesma avaliação gera sempre as mesmas mensagens, na mesma ordem: por categoria e, dentro dela, pela ordem dos casos.

| Situação | Mensagem | Quantas |
|---|---|---|
| tudo passou | "Todos os casos ocultos da rodada passaram." | 1 |
| passava na avaliação que **valeu** na rodada anterior e falha agora | regressão | 1 por caso |
| TIMEOUT | "excedeu X ms. Verifique laços sem condição de saída." | 1 por caso |
| INVALID_OUTPUT | "imprimiu algo que não é JSON no stdout. Use stderr para logs." | 1 |
| CRASHED | "encerrou com erro." **Trecho do log só nos testes públicos** (ADR 0023) | 1 |
| RUNNER_ABORTED | avaliação interrompida | 1 |
| FAILED com dica no `hints.yaml` | a dica | 1 por caso |

- **Entrada restrita por construção:** o motor recebe `CaseOutcome` (nome, rodada, status), e **não** o `CaseResult`, que carrega o esperado/recebido. Ele não tem como vazar o conteúdo de um teste oculto.
- **Regressão compara com a avaliação que valeu** (a última submissão válida da rodada anterior, congelada no fechamento), e não com uma submissão qualquer.

### `hints.yaml` no kit (opcional)
Mapa "nome do caso → dica". Fica **fora** de `tests/hidden/`: mudar as dicas não muda o `hidden_tests_hash` e não exige versão nova do kit. O `KitValidator` recusa dica para um caso que não existe, porque um nome digitado errado nunca apareceria. O kit `api-tarefas` tem uma dica por caso oculto, e um teste garante isso.

### Onde o feedback aparece
Na lista de submissões da rodada (API e tela da partida), no resultado final por rodada e no `arena evaluate` do CLI. No frontend, as mensagens são renderizadas **sem `v-html`**: os trechos entre crases viram `<code>` e o resto vira nó de texto.

### Métricas (Micrometer → Prometheus)

| Métrica | Onde | Por quê |
|---|---|---|
| `arena_queue_wait_seconds` (histograma) | worker | medida pelo **relógio do banco** (`now() - created_at`), imune a diferença de relógio entre máquinas |
| `arena_evaluation_duration_seconds` (histograma) | worker | |
| `arena_evaluations_total{outcome=done\|failed\|retried}` | worker | `retried` separa a falha que volta para a fila da definitiva |
| `arena_case_results_total{status}` | worker | séries registradas de antemão (com 0), para o `rate()` não começar vazio |
| `arena_queue_pending` (gauge) | **API** | responde mesmo sem nenhum worker no ar, que é justamente quando a fila cresce |
| `arena_rounds_evaluation_timeout_total` | API | ADR 0020 |

- O Micrometer acrescenta `_total` aos contadores. O contador da Etapa 4 se chamava `..._total` e seria exportado como `..._total_total`; foi renomeado. Os testes conferem o **texto exportado** (`scrape()`), que é o que o Prometheus lê.
- O worker ganhou um servidor HTTP **só para o Actuator**, na porta 8081 presa em `127.0.0.1`, sem nenhum controller.
- `/actuator/prometheus` da API fica sem login para o Prometheus coletar. A porta é local no Compose, e em produção vai para uma porta de gestão separada (Etapa 7).

### Dashboard opcional
Perfil `observabilidade` no Compose, com Prometheus 3.4 e Grafana 12.0. O Grafana já vem provisionado com a fonte de dados e o painel "Arena — fila e avaliações": fila, p50/p95 de espera e duração, desfechos, taxa de falha, casos por status e rodadas sem avaliação.

## Estabilização de testes do sandbox
Dois testes de ataque falharam de forma intermitente no build completo, com a máquina sob carga. Nos dois casos a causa era real e foi corrigida, sem relaxar o teste:
- **stdout de 100 MB:** o ataque montava uma string de 100 MB antes de escrever o primeiro byte, e sob carga isso passava do prazo do caso (TIMEOUT). Agora ele escreve em blocos de 64 KB: o mesmo volume, com o primeiro byte saindo na hora.
- **container "órfão" após o kill:** o `--rm` do Docker remove de forma assíncrona. O `killAndRemove` agora faz `kill` seguido de `rm -f` antes de voltar, o que também evita que o `OrphanReaper` veja um falso órfão.

## Alternativas consideradas

- **IA gerando o feedback:** fora do escopo (seção 18), não determinística, e poderia vazar o conteúdo dos testes.
- **Mostrar o diff esperado/recebido:** revela os testes ocultos.
- **Limitar a quantidade de dicas:** uma submissão do starter recebe uma dica por caso, o que é muito texto. Fica para o piloto decidir se vale agrupar.
- **Métricas só no worker:** `arena_queue_pending` sumiria justamente quando nenhum worker está no ar.

## Consequências

- O jogador entende a falha sem ver os testes. Regressões, o problema mais comum na avaliação cumulativa, ficam explícitas.
- A operação tem números para a fila e as avaliações. É o que a Etapa 7 vai precisar para dimensionar `arena.worker.concurrency`.
