# 0024 — API, persistência e fila (Etapa 3)

- **Status:** aceita (29/11/2026)
- **Data:** 29/11/2026
- **Afeta:** ESPEC seções 6, 10.3, 12, 13, 14, 16 (Etapa 3)

## Contexto

A Etapa 3 liga as peças: API (Spring Boot), PostgreSQL como banco e fila, e worker consumindo a fila e avaliando no sandbox da Etapa 2. Várias escolhas de implementação não estavam fixadas pela spec.

## Decisão

### Módulos
- **`arena-schema`**: só as migrações Flyway. A spec as colocava em `arena-api`, mas o worker também precisa do schema (nos testes). Um módulo só evita copiar SQL. A API aplica as migrações; o worker **não** migra.
- **`arena-api`** e **`arena-worker`**: aplicações Spring Boot 3.5, cada uma com seu jar (`spring-boot-maven-plugin`).

### Acesso a dados: JPA onde há agregado, SQL onde há concorrência
- **JPA** para usuários, partidas (com `@Version`), rodadas e submissões: regras de domínio e lock otimista.
- **JdbcTemplate** para a fila (`SKIP LOCKED`, fencing, `pg_notify`) e para as consultas de exibição. A concorrência precisa estar visível no SQL, e não escondida atrás de um ORM.

### Submissão (ordem das checagens e códigos HTTP)

| Situação | HTTP | `code` | Gravada? |
|---|---|---|---|
| Não é jogador da partida | 404 | `MATCH_NOT_FOUND` | não |
| Rodada não começou | 409 | `ROUND_NOT_STARTED` | não |
| Depois do prazo (relógio do servidor) | 409 | `SUBMISSION_LATE` | **sim, LATE** |
| Rodada não é a atual / partida encerrada | 409 | `ROUND_NOT_ACTIVE` | não |
| 10 tentativas na rodada (ACCEPTED + REJECTED) | 429 | `SUBMISSION_LIMIT` | não |
| Zip inválido (mesmas regras do runner) | 422 | `SUBMISSION_REJECTED` | **sim, REJECTED + motivo** |
| Upload acima de 512 KB | 413 | `UPLOAD_TOO_LARGE` | não (nem é lido) |
| Válida | **202** | — | **sim, ACCEPTED + job PENDING** |

- LATE e REJECTED são gravados mesmo respondendo com erro: `@Transactional(noRollbackFor = ApiException.class)`.
- O limite conta também os REJECTED, para que submeter lixo em sequência não seja de graça.
- `SELECT ... FOR UPDATE` na linha `match_players`: submissões simultâneas do mesmo jogador são serializadas. Há teste com 15 envios paralelos que resultam em exatamente 10 aceitos.
- O instante de recebimento é lido na primeira linha do controller. Nesse ponto o servidor já recebeu o corpo multipart inteiro: o prazo vale para "upload concluído".
- Partida de outro usuário responde **404**, não 403, para não confirmar que o id existe.

### Fila
- `claim` com a query exata da seção 13.1. A ordem é `created_at, id`, e o `id` desempata jobs criados no mesmo instante.
- **Fencing:** `complete`, `release` e `fail` só atualizam o job se `locked_by` **e** `attempts` baterem. Um worker que "acorda" depois de o job ter sido reassumido não grava nada. Há teste com o worker A travado, o B assumindo, e o A tentando gravar depois.
- Travado há mais de 60 s → `PENDING`; com 3 tentativas → `FAILED` (ADR 0020).
- Falha de infraestrutura (Docker fora) → volta para a fila. Falha **permanente** (testes do kit no worker divergem do banco, zip inválido) → `FAILED` na hora, sem nova tentativa.
- `NOTIFY evaluation_done, '<job_id>'` na mesma transação do resultado. A API vai ouvir na Etapa 4 (SSE).
- O worker busca jobs por polling a cada 500 ms. `LISTEN` no worker é otimização futura: 500 ms é pouco perto dos ~2 s de uma avaliação.

### Integridade do kit
- Na inicialização, a API registra `kits` e `kit_versions`. Se a versão X já existe **com outro hash** de testes ocultos, a API **não sobe**.
- O worker confere o hash do kit em disco contra o da partida antes de avaliar. Divergência → `FAILED`.
- `runtime_image` é gravada com o id do conteúdo (`imagem@sha256:...`), não só a tag.

### Sessão
Sessão HTTP em memória (Tomcat), suficiente para uma instância da API. Com mais de uma instância, entra Spring Session JDBC (fora do escopo do MVP).

### Ambiente local
Compose com PostgreSQL + API; worker no host (ADR 0017). As portas ficam presas em `127.0.0.1` e são configuráveis (`ARENA_DB_PORT`, `ARENA_API_PORT`): a máquina de desenvolvimento já tinha outro projeto usando 5432/8080.

## Alternativas consideradas

- **JPA para a fila:** `SKIP LOCKED` e fencing ficariam escondidos em anotações e queries nativas espalhadas.
- **Fila externa (RabbitMQ/Kafka):** fora do escopo (seção 18). O Postgres já garante "exatamente uma vez" com `SKIP LOCKED` + fencing.
- **Migrações em `arena-api` e cópia no worker:** duas fontes de verdade para o schema.
- **403 para partida de outro usuário:** revela que a partida existe.

## Consequências

- A API nunca espera a avaliação: 202 imediato, e o worker escala à parte (`arena.worker.concurrency`).
- O SSE e o agendador de prazos (Etapa 4) partem desta base: o `NOTIFY` já é emitido e as transições já passam pela `MatchStatus` com `@Version`.
