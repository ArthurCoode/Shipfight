<h1>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="frontend/public/brand/horizontal-escuro.png" />
    <img src="frontend/public/brand/horizontal-claro.png" alt="Shipfight" width="320" />
  </picture>
</h1>

Plataforma de duelos curtos de programação. O jogador evolui um projeto em 3 rodadas cronometradas e cada submissão é avaliada por **testes ocultos** dentro de um sandbox isolado. O placar é **determinístico**: a mesma submissão sempre gera a mesma pontuação, e nenhuma IA decide o vencedor.

Especificação completa: [`ESPEC-ARENA.md`](ESPEC-ARENA.md). Decisões técnicas: [`docs/decisions/`](docs/decisions/).

Código aberto sob [Apache-2.0](LICENSE). Veja [como contribuir](CONTRIBUTING.md) e a [política de segurança](SECURITY.md). O kit `api-tarefas` é de **treino**: os testes ocultos dele são públicos de propósito ([ADR 0027](docs/decisions/0027-codigo-aberto-e-kits-competitivos.md)).

## Status

| Etapa | Situação |
|---|---|
| **0 — Validação manual** | Kit e avaliador local prontos; **piloto com devs pendente** ([`docs/pilot.md`](docs/pilot.md)) |
| **1 — Núcleo Java e CLI** | Concluída: `arena-core` + `arena-cli`, 88 testes ([ADR 0021](docs/decisions/0021-nucleo-java-bibliotecas-e-pontuacao-exata.md)) |
| **2 — Runner isolado (gVisor)** | Concluída: `arena-sandbox` + 11 testes de ataque passando **com gVisor no CI** ([ADR 0022](docs/decisions/0022-sandbox.md)) |
| **3 — API, persistência e fila** | Concluída: `arena-api` + `arena-worker` + Compose; critérios de aceite passando no CI ([ADR 0024](docs/decisions/0024-api-persistencia-e-fila.md)) |
| **4 — Partida solo contra fantasma** | Concluída e passando no CI: agendador, placar, fantasmas, SSE e frontend Vue ([ADR 0025](docs/decisions/0025-partida-solo-tempo-real-e-frontend.md)). **Falta só o GIF** (gravação manual) |
| **5 — Feedback e observabilidade** | Concluída: feedback por regras + `hints.yaml`, métricas da seção 14.5 e painel Grafana ([ADR 0026](docs/decisions/0026-feedback-por-regras-e-observabilidade.md)), passando no CI |
| **6 — Duelo 1v1** | Concluída: convite, início sincronizado, W.O., isolamento entre jogadores e Glicko-2 ([ADR 0028](docs/decisions/0028-duelo-por-convite-e-rating.md)), passando no CI |
| **7 — Endurecimento e beta** | Código pronto ([ADR 0029](docs/decisions/0029-endurecimento-e-nome.md), [revisão](docs/security-review.md)); **faltam VPS, beta e assinatura** ([deploy](deploy/README.md)) |

## Estrutura

```
arena/
├── ESPEC-ARENA.md
├── docs/
│   ├── decisions/          # ADRs
│   └── pilot.md            # roteiro e registro do piloto
├── backend/                # Maven multi-módulo (Java 21)
│   ├── arena-core/         # domínio puro: kit, harness, pontuação, máquina de estados, validação de zip
│   ├── arena-sandbox/      # runner Docker + gVisor e testes de ataque
│   ├── arena-daily/        # desafios diários: modelos, gerador de testes e bot
│   ├── arena-cli/          # CLI: evaluate, score, validate
│   ├── arena-schema/       # migrações Flyway (PostgreSQL 16)
│   ├── arena-api/          # Spring Boot: auth (sessão + CSRF), kits, partidas, submissões
│   └── arena-worker/       # consome a fila (SKIP LOCKED) e avalia no sandbox
├── frontend/               # Vue 3 + TypeScript + Vite + Pinia
├── docker-compose.yml      # PostgreSQL + API (o worker roda no host); perfil "observabilidade"
├── deploy/                 # produção: Caddy (HTTPS), Compose, systemd, backup
├── observability/          # Prometheus + Grafana (painel provisionado)
├── sandbox/
│   └── python/Dockerfile   # imagem do programa do jogador
├── kits/
│   └── api-tarefas/        # kit inicial
│       ├── kit.yaml        # metadados, limites e pesos das rodadas
│       ├── spec/           # enunciados das rodadas
│       ├── starter/        # o que o jogador recebe
│       ├── tests/public/   # testes que o jogador vê (não pontuam)
│       ├── tests/hidden/   # testes que pontuam (públicos só porque este kit é de treino)
│       └── reference/      # solução de referência (valida o kit)
└── tools/
    └── arena_local.py      # avaliador local (protótipo do harness)
```

## Desafios diários

Um bot dentro do worker publica **15 desafios por dia** (5 por faixa), em **Python, JavaScript, TypeScript, Java e PHP**. Ele garante o dia de hoje e o de amanhã, e só publica o que provou no sandbox: a referência passa em tudo nas cinco linguagens e cada regra tem um teste que reprova quem a esquece ([ADR 0030](docs/decisions/0030-desafios-diarios-e-linguagens.md)).

```bash
docker build -t arena-sandbox-node:24 sandbox/node
docker build -t arena-sandbox-java:25 sandbox/java
docker build -t arena-sandbox-php:8.4 sandbox/php
echo "ARENA_DAILY_SECRET=$(openssl rand -hex 32)" > .env      # liga o bot; nunca versione
set -a; . ./.env; set +a
ARENA_DAILY_DIR=daily ARENA_KITS_DIR=kits java -jar backend/arena-worker/target/arena-worker.jar
```

Para criar um modelo novo, acrescente um bloco em `backend/arena-daily/src/main/resources/models/`. O `LibraryTest` recusa regras que nenhum teste consiga cobrar.

## Duelo 1v1 (Etapa 6)

No lobby, **Desafiar alguém** abre uma sala e gera um link de convite. O adversário entra, os dois clicam em **Estou pronto** e a rodada 1 começa para ambos com o mesmo prazo.

- Durante a rodada, ninguém vê o placar nem as submissões do outro. O placar do adversário aparece quando a rodada fecha.
- Quem desiste perde por W.O. se o outro já tiver uma submissão válida. Senão, a partida é anulada.
- O rating (Glicko-2, por linguagem e faixa) só muda em **kit competitivo**. O `api-tarefas` é de treino.

| Método | Rota | |
|---|---|---|
| POST | `/api/matches` | `mode: "DUEL"` abre a sala; o `inviteCode` vem no snapshot |
| GET | `/api/duels/{code}` | mostra o convite, sem ocupar a vaga |
| POST | `/api/duels/{code}/join` | entra; 409 `DUEL_FULL` |
| POST | `/api/matches/{id}/start` | no duelo, "estou pronto" |
| GET | `/api/me/ratings` | o próprio rating |

| Critério de aceite | Teste |
|---|---|
| Glicko-2 contra o exemplo do artigo de Glickman | `Glicko2Test.exemploDoArtigoDeGlickman` |
| Duas sessões jogando a mesma partida | `DuelSseHttpTest` (duas sessões HTTP) e execução manual com dois navegadores, Compose e worker reais |
| Abandono, resultado e desempate | `DuelTest` |

## Feedback e observabilidade (Etapa 5)

**Feedback por regras** (seção 15), gerado pelo `FeedbackEngine` do `arena-core`: determinístico, sem IA, e sem nunca revelar o conteúdo dos testes ocultos. O motor só recebe nome, rodada e status de cada caso.

| Situação | Mensagem |
|---|---|
| Todos passaram | "Todos os casos ocultos da rodada passaram." |
| Regressão | "O caso `r1_x`, da rodada 1, passava antes e agora falha: sua mudança quebrou um comportamento anterior." |
| TIMEOUT | "O caso `x` excedeu 2000 ms. Verifique laços sem condição de saída." |
| INVALID_OUTPUT | "Seu programa imprimiu algo que não é JSON no stdout. Use stderr para logs." |
| CRASHED | "Seu programa encerrou com erro." (trecho do log só nos testes **públicos**, ADR 0023) |
| FAILED com dica | "Dica para `x`: …" (de `kits/<kit>/hints.yaml`) |

Aparece na tela da partida (última submissão), no resultado final por rodada e no `arena evaluate`.

**Métricas** (seção 14.5) em `/actuator/prometheus`:
- **API** (porta de gestão `:8082`, nunca publicada): `arena_queue_pending`, `arena_rounds_evaluation_timeout_total`;
- **worker** (`127.0.0.1:8081`): `arena_queue_wait_seconds`, `arena_evaluation_duration_seconds`, `arena_evaluations_total{outcome}`, `arena_case_results_total{status}`.

**Painel** (opcional):

```bash
docker compose --profile observabilidade up -d
# Prometheus: http://localhost:9090 · Grafana: http://localhost:3000 → pasta "Shipfight" (sem login, só leitura)
# Portas ocupadas? ARENA_PROMETHEUS_PORT=19090 ARENA_GRAFANA_PORT=13000
```

| Critério de aceite | Teste |
|---|---|
| Cada categoria de falha gera a mensagem correta | `FeedbackEngineTest` (12 testes), `MatchFlowTest.feedbackApontaRegressaoEDicaSemRevelarOEsperado` |
| Métricas visíveis em `/actuator/prometheus` | `HardeningHttpTest` (API) e `WorkerMetricsTest` (texto exportado do worker); verificado também com Prometheus + Grafana reais |

## Jogando (Etapa 4)

> 🎬 **GIF da partida:** _a gravar_ (ver "Gravando a demonstração" abaixo).

1. Suba o backend como em "Rodando a plataforma" (Compose + worker).
2. Frontend:

```bash
cd frontend
npm ci
npm run dev                                   # http://localhost:5173
# API em outra porta?  VITE_API_TARGET=http://127.0.0.1:18080 npm run dev   (PowerShell: $env:VITE_API_TARGET=...)
```

Telas: **landing** (`/`); **login/cadastro**; **painel** (desempenho, partidas abertas, rating); **jogar** (modalidade, linguagem, faixa e desafio); **sala** (animação guiada pelo estado do servidor); **partida** (cronômetro do servidor, enunciado, upload do zip, submissões em tempo real, barra do fantasma); **resultado** (placar por rodada, casos, comparação com o fantasma); **histórico**.

Como a partida funciona:
- **O servidor controla o relógio.** A cada segundo, rodadas com prazo vencido fecham, e a próxima abre quando a avaliação termina, com pelo menos 10 s de intervalo e no máximo 120 s de espera.
- **O placar da rodada congela no fechamento.** Uma avaliação que termine depois não muda o placar.
- **Fantasma:** fantasmas reais (gravados de partidas terminadas) têm preferência; sem nenhum, entra o sintético de referência.
- **Tempo real por SSE**, mas a fonte da verdade é o snapshot: recarregar a página restaura tudo.
- **O cronômetro usa `performance.now()`**, então mudar o relógio do computador não o afeta.

### Gravando a demonstração

```bash
ARENA_ROUND_DURATION_OVERRIDE=60s docker compose up --build -d      # rodadas de 60 s, só para demo
```

Grave a tela (ex.: ScreenToGif no Windows) jogando uma partida com a solução de `kits/api-tarefas/reference/main.py` e salve como `docs/demo.gif`.

### Critérios de aceite da Etapa 4

| Critério | Como foi verificado |
|---|---|
| Partida de ponta a ponta sem intervenção manual | `MatchFlowTest.partidaCompletaSemIntervencaoManual` + execução real (Compose + worker + Vite): 3 rodadas, 350/350, WIN |
| Recarregar a página restaura o estado | snapshot `GET /api/matches/{id}` é a fonte da verdade; o front recarrega em toda (re)conexão SSE |
| Cronômetro não depende do relógio do cliente | `serverClock.spec.ts` (relógio adiantado em 1h30 e atrasado em anos) |
| GIF da partida no README | **pendente** (gravação manual) |

## Rodando a plataforma (Etapa 3)

```
Navegador/curl ──REST──▶ arena-api (Compose) ──▶ PostgreSQL (Compose) ◀── arena-worker (host) ──▶ sandbox Docker
                 202 Accepted          submissão + job na mesma transação     SKIP LOCKED, fencing, NOTIFY
```

```bash
# 1. Imagem do sandbox (uma vez) e build dos jars
docker build -t arena-sandbox-python:3.12 sandbox/python
cd backend && ./mvnw -DskipTests package && cd ..        # Windows: .\mvnw.cmd

# 2. PostgreSQL + API
docker compose up --build -d
#    porta ocupada por outro projeto?  ARENA_DB_PORT=15432 ARENA_API_PORT=18080 docker compose up --build -d

# 3. Worker no host (ele controla o Docker; ADR 0017)
ARENA_KITS_DIR=kits java -jar backend/arena-worker/target/arena-worker.jar
#    sem gVisor (Windows/macOS, só dev): ARENA_ALLOW_INSECURE_RUNTIME=true
#    banco em outra porta:              ARENA_DB_URL=jdbc:postgresql://localhost:15432/arena
```

Fluxo de um jogador com `curl` (sessão em cookie e CSRF no header `X-XSRF-TOKEN`):

```bash
API=http://127.0.0.1:8080/api; J=cookies.txt
xsrf() { grep XSRF-TOKEN $J | awk '{print $7}'; }
curl -s -c $J -b $J $API/auth/csrf
curl -s -c $J -b $J -H "X-XSRF-TOKEN: $(xsrf)" -H 'Content-Type: application/json' \
  -d '{"email":"eu@arena.dev","displayName":"Eu","password":"senha-forte-123"}' $API/auth/register
curl -s -c $J -b $J -H "X-XSRF-TOKEN: $(xsrf)" -H 'Content-Type: application/json' \
  -d '{"email":"eu@arena.dev","password":"senha-forte-123"}' $API/auth/login
curl -s -c $J -b $J -H "X-XSRF-TOKEN: $(xsrf)" -H 'Content-Type: application/json' \
  -d '{"kitId":"api-tarefas","tier":"JUNIOR","mode":"SOLO_GHOST"}' $API/matches     # → {"matchId": ...}
curl -s -c $J -b $J -H "X-XSRF-TOKEN: $(xsrf)" -X POST $API/matches/<id>/start
curl -s -c $J -b $J -H "X-XSRF-TOKEN: $(xsrf)" -F "file=@solucao.zip" $API/matches/<id>/rounds/1/submissions   # 202
curl -s -b $J $API/matches/<id>/rounds/1/submissions   # QUEUED → RUNNING → DONE 6/6
```

### Endpoints da Etapa 3

| Método | Rota | |
|---|---|---|
| GET | `/api/auth/csrf` | entrega o cookie `XSRF-TOKEN` |
| POST | `/api/auth/register`, `/api/auth/login`, `/api/auth/logout` | sessão com cookie `HttpOnly` |
| GET | `/api/me` | usuário logado |
| GET | `/api/kits`, `/api/kits/{id}/starter.zip` | o starter **não** inclui testes (ADR 0015) |
| POST | `/api/matches` | `{kitId, tier, mode: "SOLO_GHOST"}` → 201 |
| POST | `/api/matches/{id}/start`, `/api/matches/{id}/abandon` | transições pela `MatchStatus` do core |
| GET | `/api/matches/{id}` | snapshot com `serverTime` e o prazo da rodada |
| GET | `/api/matches/{id}/rounds/{n}/spec`, `/public-tests` | 403 antes de a rodada começar |
| POST | `/api/matches/{id}/rounds/{n}/submissions` | **202**; 409 LATE; 422 REJECTED; 429 limite |
| GET | `/api/matches/{id}/rounds/{n}/submissions` | minhas submissões e resultados (sem stderr: ADR 0023) |

Erros saem em Problem Details (RFC 7807), com a propriedade `code`. A tabela completa está na ADR 0024.

### Critérios de aceite da Etapa 3

| Critério | Teste |
|---|---|
| Submissão → job → resultado gravado | `SubmissionTest` (202 + job na mesma transação) e `SandboxEvaluationTest` (job → sandbox → resultado) |
| 2 workers e 20 jobs: cada job **exatamente uma vez** | `JobQueueTest.doisWorkersE20JobsCadaJobEProcessadoExatamenteUmaVez` |
| Worker morto no meio de um job → job retomado | `JobQueueTest.workerQueCaiNoMeioDoJobTemOJobRetomadoPorOutro` (com fencing) |
| Submissão após o prazo → `409` e `LATE` | `SubmissionTest.submissaoDepoisDoPrazoResponde409EFicaGravadaComoLate` |

Todos rodam com PostgreSQL 16 real via Testcontainers.

## Backend Java (Etapa 1)

Requisitos: JDK 21+ e Python 3.12+ (os testes rodam as soluções do kit). O Maven não precisa ser instalado: o projeto usa o Maven Wrapper.

```bash
cd backend
./mvnw verify          # Windows (PowerShell): .\mvnw.cmd verify
```

Se o Python não estiver no PATH como `python` (Windows) ou `python3` (Linux/macOS), defina `ARENA_PYTHON`.

O build gera `backend/arena-cli/target/arena-cli.jar`. As avaliações rodam **no sandbox** por padrão, então construa a imagem uma vez:

```bash
docker build -t arena-sandbox-python:3.12 sandbox/python
```

```bash
java -jar backend/arena-cli/target/arena-cli.jar validate --kit kits/api-tarefas
java -jar backend/arena-cli/target/arena-cli.jar evaluate --kit kits/api-tarefas --round 3 \
  --submission submissao.zip            # pasta ou .zip
java -jar backend/arena-cli/target/arena-cli.jar score --kit kits/api-tarefas \
  --round1 r1.zip --round2 r2.zip --round3 r3.zip
```

- **Sem gVisor, o runner recusa rodar.** No Windows/macOS (Docker Desktop, sem gVisor), para desenvolvimento: `ARENA_ALLOW_INSECURE_RUNTIME=true` (PowerShell: `$env:ARENA_ALLOW_INSECURE_RUNTIME="true"`). Cada job mostra um aviso em vermelho. Nunca use em produção.
- `--trusted` roda localmente, sem sandbox: só para código seu ou do kit.
- Zips e pastas passam pela mesma validação (zip slip, zip bomb, symlink, extensões...). Uma recusa sai com código 3.

### Testes de ataque (Etapa 2)

`backend/arena-sandbox` roda cada ataque da seção 11.4 contra o Docker de verdade: laço infinito, fork bomb, 2 GB de memória, rede, segredos do host, escrita em `/app`, execução em `/tmp`, 100 MB no stdout, busca pelos testes ocultos e privilégios. A explicação de cada flag do `docker run` está na [ADR 0022](docs/decisions/0022-sandbox.md).

```powershell
# Windows, desenvolvimento (runc, sem gVisor):
$env:ARENA_ALLOW_INSECURE_RUNTIME = "true"
.\mvnw.cmd verify
```

Sem Docker, os testes de ataque são **pulados**. No CI, o GitHub Actions instala o gVisor e roda com `ARENA_REQUIRE_SANDBOX=true` e `ARENA_REQUIRE_GVISOR=true`: um ataque pulado ou sem gVisor vira **falha**.

### Organização do `arena-core`

| Pacote | Responsabilidade |
|---|---|
| `kit` | `KitLoader` (kit.yaml → records), `KitValidator`, `TreeHash` (hash dos testes ocultos) |
| `testcase` | Parser dos `.jsonl` |
| `json` | `JsonMatcher`: comparação da resposta com o `expect` |
| `harness` | `Harness` (reset, timeouts, reinícios), `PlayerProcess` (pipes seguros), `ProgramLauncher` (ponto de troca para o sandbox) |
| `scoring` | `ScoreCalculator` (exato, uma única divisão HALF_UP), `TieBreaker` |
| `match` | `MatchStatus`: máquina de estados imutável da partida |
| `evaluation` | `SubmissionEvaluator`: o ponto de entrada que o CLI e o futuro worker usam |
| `submission` | `SubmissionExtractor` (validação e extração do zip, seção 11.3), `DirectoryPackager` |

E no `arena-sandbox`: `DockerSandboxLauncher` (o `docker run` com todas as flags), `SandboxRuntime` (trava do gVisor), `JobWorkspace` (pasta do job, apagada no fim), `OrphanReaper` e `DockerClient`.

### Critérios de aceite da Etapa 1

| Critério | Teste |
|---|---|
| `reference/` → 350/350; `starter/` → 0/350 | `KitEvaluationTest` |
| Mesma entrada 5× → saída idêntica | `KitEvaluationTest.mesmaSubmissao5VezesGeraResultadoIdentico` |
| Pontuação e desempate | `ScoreCalculatorTest`, `TieBreakerTest` |
| Máquina de estados (válidas e inválidas) | `MatchStatusTest` |
| Mesmos números do avaliador Python (hash, 190,38) | `TreeHashTest`, `KitEvaluationTest` |

## Avaliador local (Etapa 0)

Script Python único que implementa o protocolo da seção 8 da spec: JSON Lines por stdin/stdout, reset antes de cada caso, timeout por caso, reinício após crash e validação de zip. É a referência de comportamento para a reimplementação em Java da Etapa 1.

Requisitos: Python 3.12+, `python -m pip install pyyaml` (só para comandos que leem o `kit.yaml`) e Docker Desktop (para `--docker`).

```bash
# Valida o kit: reference 100%, cada caso novo falha no starter, folga de tempo, determinismo
python tools/arena_local.py validate --kit kits/api-tarefas

# Jogador: roda testes públicos e vê o diff de cada falha
python tools/arena_local.py run --program kits/api-tarefas/starter --tests kits/api-tarefas/tests/public/round-1.jsonl

# Organizador: avalia uma submissão contra os ocultos (rodada 3 = ocultos 1..3)
python tools/arena_local.py evaluate --kit kits/api-tarefas --round 3 --docker --program submissao.zip

# Placar de uma partida inteira
python tools/arena_local.py score --kit kits/api-tarefas --trusted \
  --round1 kits/api-tarefas/reference --round2 kits/api-tarefas/reference --round3 kits/api-tarefas/reference
```

**Segurança:** `evaluate` e `score` exigem `--docker` (container sem rede, só leitura, com limites de memória, CPU e processos) ou `--trusted` (código seu ou do kit). No Windows o Docker roda com `runc`, sem gVisor. Isso basta para o piloto, mas não para produção: o isolamento definitivo é a Etapa 2.

### Resultados de referência do kit `api-tarefas` 1.0.0

| Submissão | Pontuação |
|---|---|
| `reference/` | 350,00 / 350 |
| `starter/` | 0,00 / 350 |
| Só a rodada 1 resolvida, submetida nas 3 rodadas | 190,38 / 350 (a avaliação cumulativa pune o que falta) |

`hidden_tests_hash`: `b9a7094f0f9f329b3eb398da3d9fc33a253f719dbf8a84fb84ca2db0b611bb9d`

### Comportamentos verificados

| Cenário | Resultado |
|---|---|
| `while True: pass` | `TIMEOUT` por caso; após 3 reinícios, `RUNNER_ABORTED` |
| `print` de debug no stdout | `INVALID_OUTPUT` |
| Erro de sintaxe | `CRASHED` |
| 100 MB no stdout | `INVALID_OUTPUT`, memória do avaliador limitada |
| 100 MB no stderr | Avaliação normal (stderr drenado e truncado em 64 KB) |
| Zip com `../../evil.py` | Rejeitado (`INVALID_PATH`) antes de executar |
| Zip bomb | Rejeitado (`UNCOMPRESSED_TOO_LARGE`) |
| Zip com `__pycache__` | Rejeitado com dica |
| Zip com uma pasta raiz | Aceito (prefixo removido) |
