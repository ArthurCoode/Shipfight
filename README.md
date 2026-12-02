<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="frontend/public/brand/horizontal-escuro.png" />
  <img src="frontend/public/brand/horizontal-claro.png" alt="Shipfight" width="340" />
</picture>

**Duelos curtos de programação: evolua um projeto em 3 rodadas cronometradas, com testes ocultos decidindo quem vence.**

[![CI](https://github.com/ArthurCoode/Shipfight/actions/workflows/ci.yml/badge.svg)](https://github.com/ArthurCoode/Shipfight/actions/workflows/ci.yml)
[![Licença](https://img.shields.io/badge/licen%C3%A7a-Apache--2.0-4F9CF9)](LICENSE)

Java 21 · Spring Boot 3.5 · PostgreSQL 16 · Docker + gVisor · Vue 3 · TypeScript · Vite · Pinia

<img src="docs/images/landing.png" alt="Página inicial do Shipfight: título 'Não apenas escreva código. Prove do que você é capaz.' sobre uma prévia de partida com placar, trecho de código e testes ocultos passando" width="900">

</div>

---

## Sumário

1. [O que é o Shipfight](#1-o-que-é-o-shipfight)
2. [Destaques](#2-destaques)
3. [Telas](#3-telas)
4. [Como uma partida acontece](#4-como-uma-partida-acontece)
5. [Arquitetura](#5-arquitetura)
6. [Avaliação e sandbox](#6-avaliação-e-sandbox)
7. [Desafios diários](#7-desafios-diários)
8. [Duelo 1v1 e rating](#8-duelo-1v1-e-rating)
9. [Envio por repositório Git](#9-envio-por-repositório-git)
10. [Feedback e observabilidade](#10-feedback-e-observabilidade)
11. [Segurança](#11-segurança)
12. [Stack](#12-stack)
13. [Como rodar](#13-como-rodar)
14. [Usando a API](#14-usando-a-api)
15. [Testes](#15-testes)
16. [CI](#16-ci)
17. [Variáveis de ambiente](#17-variáveis-de-ambiente)
18. [Estrutura do repositório](#18-estrutura-do-repositório)
19. [Limitações conhecidas](#19-limitações-conhecidas)
20. [Histórico do projeto](#20-histórico-do-projeto)
21. [Licença e contribuição](#21-licença-e-contribuição)

---

## 1. O que é o Shipfight

O Shipfight é uma competição de **construção de software**. Em vez de resolver um algoritmo isolado, o jogador recebe
um projeto pequeno (o *starter*) e o evolui em **3 rodadas cronometradas**. Cada rodada pede uma funcionalidade nova, e
o código de cada envio é avaliado por **testes ocultos** dentro de um sandbox isolado, cobrando também tudo o que as
rodadas anteriores pediram.

O placar é **determinístico**: a mesma submissão sempre gera a mesma pontuação, e nenhuma IA decide o vencedor. Dá para
jogar contra o **fantasma** (a gravação de uma partida real, reproduzida no mesmo ritmo) ou num **duelo 1v1** ao vivo,
por convite.

> [!IMPORTANT]
> **Projeto de estudo e portfólio, em beta fechado.** O Shipfight ainda não está publicado: é para clonar e rodar.
> O kit `api-tarefas` é de **treino**, e os testes ocultos dele são públicos de propósito
> ([ADR 0027](docs/decisions/0027-codigo-aberto-e-kits-competitivos.md)). Kits competitivos, que valem rating, nunca
> entram neste repositório.

A especificação completa está em [`ESPEC-ARENA.md`](ESPEC-ARENA.md), e cada decisão técnica tem um ADR em
[`docs/decisions/`](docs/decisions/).

## 2. Destaques

| | |
|---|---|
| **Placar exato e reproduzível** | Pontuação com `BigDecimal` e uma única divisão `HALF_UP`. A mesma submissão avaliada 5 vezes gera saída idêntica, e um teste prova isso. |
| **Avaliação cumulativa** | A rodada 3 roda os testes ocultos das rodadas 1, 2 e 3. Quebrar o que já funcionava custa ponto, e o feedback aponta a regressão. |
| **Sandbox com gVisor** | Cada avaliação roda num contêiner novo, sem rede, só leitura e com memória, CPU, processos e tempo limitados. 11 testes de ataque rodam **com gVisor no CI**, e um ataque pulado vira falha. |
| **Fila no PostgreSQL** | `SELECT … FOR UPDATE SKIP LOCKED`, com *fencing token*: com 2 workers e 20 jobs, cada job roda exatamente uma vez, e um worker que cai no meio tem o job retomado. |
| **O servidor controla o relógio** | O prazo da rodada é do servidor. O cronômetro da tela usa `performance.now()`, e mudar o relógio do computador não muda nada. |
| **15 desafios por dia** | Um bot gera e publica 5 desafios por faixa, em 5 linguagens. Só publica o que provou no sandbox: a referência passa em tudo, e cada regra tem um teste que reprova quem a esquece. |
| **Envio por repositório Git** | O jogador cola o link do GitHub ou do GitLab, e o servidor avalia o último commit. Os hosts são fixos, contra SSRF, e o commit avaliado fica gravado. O .zip continua valendo. |
| **Testar antes de enviar** | O modo "Testar" roda os testes públicos com diagnóstico completo, não gasta envio e vai para uma fila de prioridade menor. |
| **Feedback por regras, sem IA** | As mensagens vêm de regras determinísticas e nunca revelam o conteúdo dos testes ocultos. |
| **Duelo com Glicko-2** | Início sincronizado, isolamento total entre os jogadores durante a rodada, W.O. e rating por linguagem e faixa. |

## 3. Telas

<table>
  <tr>
    <td width="50%"><img src="docs/images/partida.png" alt="Partida em andamento: cronômetro, placar contra o fantasma, enunciado da rodada e painel para testar ou enviar o último commit do repositório"></td>
    <td width="50%"><img src="docs/images/saguao.png" alt="Saguão da partida: jogador contra o fantasma e os passos para preparar o repositório antes de começar"></td>
  </tr>
  <tr>
    <td><img src="docs/images/jogar.png" alt="Tela de encontrar partida: modalidade, linguagem, faixa e desafios do dia"></td>
    <td><img src="docs/images/painel.png" alt="Painel com resumo de desempenho, rating, partidas recentes e desafios de hoje"></td>
  </tr>
  <tr>
    <td colspan="2" align="center"><img src="docs/images/celular.png" alt="Página inicial no celular" width="260"></td>
  </tr>
</table>

- **Landing** com uma prévia de partida (placar, diff do código e testes ocultos passando).
- **Painel** com desempenho, rating, partidas recentes e os desafios do dia por faixa.
- **Jogar**: modalidade (fantasma ou duelo), linguagem, faixa e desafio, com as rodadas e o tempo de cada uma.
- **Saguão**: quem enfrenta quem e os quatro passos para preparar o repositório antes de o relógio começar.
- **Partida**: cronômetro do servidor, enunciado, barra do fantasma, "Testar" e "Enviar" pelo repositório ou por .zip, e
  os envios atualizando em tempo real.
- **Resultado**, **histórico**, **rating**, **conta** (trocar senha, apagar conta) e **relatar problema**.
- **Marca própria**: azul `#4F9CF9` e laranja `#FF7A1A` sobre `#0E1116`, os dois lados de um duelo
  ([`docs/brand.md`](docs/brand.md)).

## 4. Como uma partida acontece

```mermaid
sequenceDiagram
    participant J as Jogador
    participant F as Frontend (Vue)
    participant A as API (Spring Boot)
    participant P as PostgreSQL
    participant W as Worker
    participant S as Sandbox (gVisor)

    J->>F: Começar a rodada 1
    F->>A: POST /matches/{id}/start
    A->>P: rodada ROUND_ACTIVE, prazo do servidor
    A-->>F: snapshot + SSE
    J->>F: Enviar o último commit
    F->>A: POST /rounds/1/submissions/repo
    A->>A: busca o zip do commit (GitHub/GitLab) e valida
    A->>P: submissão + job na mesma transação, NOTIFY
    A-->>F: 202 Accepted
    W->>P: SKIP LOCKED pega o job
    W->>S: docker run --runtime=runsc, sem rede
    S-->>W: respostas JSON Lines
    W->>P: resultado por caso + pontuação
    P-->>A: NOTIFY
    A-->>F: SSE: envio avaliado, placar atualizado
```

- **O snapshot é a fonte da verdade.** O SSE só avisa que algo mudou: recarregar a página restaura tudo.
- **A rodada fecha no prazo.** A cada segundo, rodadas vencidas fecham, e a próxima abre quando a avaliação termina,
  com pelo menos 10 s de intervalo. Um jogador também pode **concluir a rodada** antes.
- **O placar congela no fechamento.** Uma avaliação que termine depois não muda o placar.
- **Fantasma:** gravações de partidas reais têm preferência. Sem nenhuma, entra o fantasma sintético de referência.

## 5. Arquitetura

```mermaid
flowchart LR
    subgraph Navegador
        B[Vue 3 + Pinia]
    end

    subgraph Servidor
        C["Caddy<br/>HTTPS"]
        A["arena-api<br/>Spring Boot"]
        P[(PostgreSQL 16<br/>dados + fila)]
        W["arena-worker<br/>no host"]
        D["Docker + gVisor<br/>um contêiner por avaliação"]
    end

    G["GitHub / GitLab<br/>hosts fixos"]

    B -- "sessão em cookie HttpOnly + CSRF" --> C --> A
    A -- "SSE" --> B
    A --> P
    W -- "SKIP LOCKED · fencing" --> P
    W --> D
    A -- "zip do commit" --> G
```

O backend é um projeto Maven com módulos de fronteiras claras:

| Módulo | Responsabilidade |
|---|---|
| `arena-core` | Domínio puro: kits, harness (JSON Lines), pontuação exata, desempate, máquina de estados, validação de zip e feedback |
| `arena-sandbox` | O `docker run` com todas as restrições, a trava do gVisor e os testes de ataque |
| `arena-daily` | Desafios diários: modelos, gerador de testes e o bot |
| `arena-cli` | `evaluate`, `score` e `validate`, para organizadores e autores de kits |
| `arena-schema` | Migrações Flyway |
| `arena-api` | Spring Boot: autenticação, kits, partidas, submissões, envio por repositório, duelo, rating e SSE |
| `arena-worker` | Consome a fila e avalia no sandbox; roda no host porque controla o Docker ([ADR 0017](docs/decisions/0017-worker-no-host.md)) |

## 6. Avaliação e sandbox

O programa do jogador conversa com o avaliador por **JSON Lines** em stdin/stdout. Antes de cada caso o estado é
zerado, cada caso tem um tempo limite, e um programa que trava é reiniciado (até 3 vezes).

| Comportamento do programa | Resultado |
|---|---|
| `while True: pass` | `TIMEOUT` no caso; depois de 3 reinícios, `RUNNER_ABORTED` |
| `print` de depuração no stdout | `INVALID_OUTPUT` (use stderr para logs) |
| Erro de sintaxe | `CRASHED` |
| 100 MB no stdout | `INVALID_OUTPUT`, com a memória do avaliador limitada |
| Zip com `../../evil.py`, zip bomb ou symlink | Recusado antes de executar |

O sandbox foi atacado de propósito: laço infinito, fork bomb, 2 GB de memória, acesso à rede, segredos do host,
escrita em `/app`, execução em `/tmp`, busca pelos testes ocultos e escalada de privilégio. Cada flag do `docker run`
está explicada na [ADR 0022](docs/decisions/0022-sandbox.md). **Sem gVisor, o runner se recusa a rodar**, a não ser
com `ARENA_ALLOW_INSECURE_RUNTIME=true`, que só serve para desenvolvimento no Windows ou no macOS.

## 7. Desafios diários

Um bot dentro do worker publica **15 desafios por dia** (5 por faixa) em **Python, JavaScript, TypeScript, Java e
PHP**. Ele garante o dia de hoje e o de amanhã, e só publica o que provou no sandbox: a referência passa em tudo nas
cinco linguagens, e cada regra tem um teste que reprova quem a esquece
([ADR 0030](docs/decisions/0030-desafios-diarios-e-linguagens.md)).

Para criar um modelo novo, acrescente um bloco em `backend/arena-daily/src/main/resources/models/`. O `LibraryTest`
recusa regras que nenhum teste consiga cobrar.

## 8. Duelo 1v1 e rating

Em **Jogar → Duelo 1v1**, o jogador abre uma sala e recebe um link de convite. O adversário entra, os dois clicam em
**Estou pronto** e a rodada 1 começa para ambos com o mesmo prazo
([ADR 0028](docs/decisions/0028-duelo-por-convite-e-rating.md)).

- Durante a rodada, ninguém vê o placar nem os envios do outro. O placar do adversário aparece quando a rodada fecha.
- Quem desiste perde por W.O. se o outro já tiver um envio válido; senão, a partida é anulada.
- O rating (Glicko-2, por linguagem e faixa) só muda em **kit competitivo**. O `Glicko2Test` confere o exemplo do
  artigo de Glickman.

## 9. Envio por repositório Git

O jogador trabalha no próprio editor, faz `git push` e clica em **Enviar o último commit**
([ADR 0032](docs/decisions/0032-envio-por-repositorio.md)).

- **Só repositórios públicos** do GitHub e do GitLab. Do link saem só o caminho e o ramo; o servidor monta os
  endereços sobre hosts fixos e **nunca acessa o endereço digitado**, o que impede SSRF.
- **Commit fixado:** primeiro o servidor descobre o commit atual do ramo; depois baixa o zip **daquele** commit, que
  fica gravado no envio.
- **Tetos:** 5 MB de download, 1 MB por arquivo e 2 MB de código. Só o código da linguagem da partida vai para a
  avaliação, pelas mesmas regras do .zip.
- **Vale a hora do clique**, não o fim do download: a rede do GitHub não tira o ponto de ninguém.
- No saguão, quatro passos preparam tudo: baixar o starter, criar o repositório (com `github.com/new` já preenchido e
  um nome com sufixo aleatório), os comandos `git` prontos e um botão **Verificar**.

## 10. Feedback e observabilidade

O feedback vem do `FeedbackEngine`, por regras: determinístico, sem IA, e sem acesso ao conteúdo dos testes ocultos
(o motor só recebe nome, rodada e status de cada caso).

| Situação | Mensagem |
|---|---|
| Regressão | "O caso `r1_x`, da rodada 1, passava antes e agora falha: sua mudança quebrou um comportamento anterior." |
| `TIMEOUT` | "O caso `x` excedeu 2000 ms. Verifique laços sem condição de saída." |
| `INVALID_OUTPUT` | "Seu programa imprimiu algo que não é JSON no stdout. Use stderr para logs." |
| `FAILED` com dica | "Dica para `x`: …" (de `kits/<kit>/hints.yaml`) |

Métricas em `/actuator/prometheus`: a API expõe a fila e os timeouts de avaliação (porta de gestão `8082`, nunca
publicada); o worker expõe espera na fila, duração das avaliações e resultados por caso (`127.0.0.1:8081`). Há um
painel Grafana provisionado:

```bash
docker compose --profile observabilidade up -d
# Prometheus: http://localhost:9090 · Grafana: http://localhost:3000 → pasta "Shipfight"
```

Em produção, [`deploy/check.sh`](deploy/check.sh) avisa por ntfy, Slack ou Discord quando o worker ou o site caem, os
desafios do dia faltam, a fila demora, o backup envelhece, o disco enche ou chega um relato novo.

## 11. Segurança

- **Sessão em cookie `HttpOnly`** com CSRF em header, senhas com BCrypt, revogação de sessões antigas ao trocar
  a senha (`session_version`) e redefinição por link de uso único, válido por 1 hora.
- **Cadastro por convite** no beta (`ARENA_INVITE_ONLY`); os códigos ficam guardados só como hash SHA-256.
- **Limites de requisição:** 30 por minuto por usuário (60 por IP sem login), cotas próprias para envios e SSE, e 12
  buscas de repositório por minuto.
- **Isolamento entre jogadores:** durante a rodada, nenhuma rota devolve o placar ou os envios do adversário. O
  `RouteAuthorizationTest` passa por todas as rotas.
- **Testes ocultos nunca saem do servidor.** O starter não os inclui, o stderr só aparece nos testes públicos
  ([ADR 0023](docs/decisions/0023-stderr-dos-testes-ocultos.md)), e o feedback não conhece o esperado.
- **Apagar a conta** anonimiza o usuário. Revisão de segurança em [`docs/security-review.md`](docs/security-review.md)
  e política de divulgação em [`SECURITY.md`](SECURITY.md).

## 12. Stack

| Camada | Tecnologias |
|---|---|
| Backend | Java 21, Spring Boot 3.5, Spring Security, JDBC, Flyway, Micrometer |
| Banco e fila | PostgreSQL 16 (`SKIP LOCKED`, `LISTEN/NOTIFY`) |
| Sandbox | Docker, gVisor (`runsc`), imagens próprias para Python, Node, Java e PHP |
| Frontend | Vue 3, TypeScript, Vite, Pinia, Vue Router, Vitest |
| Infra | Docker Compose, Caddy (HTTPS), systemd, Prometheus, Grafana |
| Testes | JUnit 5, Testcontainers, MockMvc, Vitest, GitHub Actions com gVisor |

## 13. Como rodar

Requisitos: **JDK 21+**, **Docker**, **Node 22+** e **Python 3.12+** (alguns testes rodam as soluções do kit). O
Maven vem pelo wrapper.

```bash
# 1. Imagens do sandbox (uma vez)
docker build -t arena-sandbox-python:3.12 sandbox/python
docker build -t arena-sandbox-node:24 sandbox/node
docker build -t arena-sandbox-java:25 sandbox/java
docker build -t arena-sandbox-php:8.4 sandbox/php

# 2. Jars
cd backend && ./mvnw -DskipTests package && cd ..        # Windows: .\mvnw.cmd

# 3. PostgreSQL + API
docker compose up --build -d
#    portas ocupadas?  ARENA_DB_PORT=15432 ARENA_API_PORT=18080 docker compose up --build -d

# 4. Worker no host (com o bot dos desafios diários)
echo "ARENA_DAILY_SECRET=$(openssl rand -hex 32)" > .env      # nunca versione
set -a; . ./.env; set +a
ARENA_KITS_DIR=kits ARENA_DAILY_DIR=daily java -jar backend/arena-worker/target/arena-worker.jar
#    sem gVisor (Windows/macOS, só dev): ARENA_ALLOW_INSECURE_RUNTIME=true
#    banco em outra porta:              ARENA_DB_URL=jdbc:postgresql://localhost:15432/arena

# 5. Frontend
cd frontend && npm ci && npm run dev                        # http://localhost:5173
#    API em outra porta?  VITE_API_TARGET=http://127.0.0.1:18080 npm run dev
```

Para gravar uma demonstração com rodadas de 60 s: `ARENA_ROUND_DURATION_OVERRIDE=60s docker compose up -d`.

Produção (VPS com Caddy, Compose, systemd, backup e alertas): [`deploy/README.md`](deploy/README.md). Administração do
beta (convites, redefinição de senha, relatos): [`deploy/admin.sh`](deploy/admin.sh).

### CLI

```bash
java -jar backend/arena-cli/target/arena-cli.jar validate --kit kits/api-tarefas
java -jar backend/arena-cli/target/arena-cli.jar evaluate --kit kits/api-tarefas --round 3 --submission solucao.zip
java -jar backend/arena-cli/target/arena-cli.jar score --kit kits/api-tarefas --round1 r1.zip --round2 r2.zip --round3 r3.zip
```

## 14. Usando a API

Sessão em cookie e CSRF no header `X-XSRF-TOKEN`. Erros saem em Problem Details (RFC 7807), com a propriedade `code`.

```bash
API=http://127.0.0.1:8080/api; J=cookies.txt
xsrf() { grep XSRF-TOKEN $J | awk '{print $7}'; }
curl -s -c $J -b $J $API/auth/csrf
curl -s -c $J -b $J -H "X-XSRF-TOKEN: $(xsrf)" -H 'Content-Type: application/json' \
  -d '{"email":"eu@exemplo.dev","displayName":"Eu","password":"uma-senha-longa"}' $API/auth/register
curl -s -c $J -b $J -H "X-XSRF-TOKEN: $(xsrf)" -H 'Content-Type: application/json' \
  -d '{"kitId":"api-tarefas","tier":"JUNIOR","mode":"SOLO_GHOST"}' $API/matches       # → {"matchId": ...}
curl -s -c $J -b $J -H "X-XSRF-TOKEN: $(xsrf)" -X POST $API/matches/<id>/start
curl -s -c $J -b $J -H "X-XSRF-TOKEN: $(xsrf)" -F "file=@solucao.zip" $API/matches/<id>/rounds/1/submissions   # 202
```

| Método | Rota | |
|---|---|---|
| GET | `/api/auth/csrf`, `/api/auth/config` | cookie `XSRF-TOKEN`; se o cadastro exige convite |
| POST | `/api/auth/register`, `/login`, `/logout`, `/password-reset` | sessão com cookie `HttpOnly` |
| GET, DELETE | `/api/me` | usuário logado; apagar a conta |
| GET | `/api/kits`, `/api/kits/{id}/starter.zip` | o starter **não** inclui testes |
| POST | `/api/matches` | `{kitId, tier, mode, language}`; `DUEL` devolve o `inviteCode` |
| POST | `/api/matches/{id}/start`, `/abandon` | no duelo, `start` é "estou pronto" |
| GET | `/api/matches/{id}` | snapshot com `serverTime` e o prazo da rodada |
| GET | `/api/matches/{id}/rounds/{n}/spec`, `/public-tests` | 403 antes de a rodada começar |
| POST | `/api/matches/{id}/rounds/{n}/submissions` | **202**; 409 `LATE`; 422 recusado; 429 limite |
| POST | `/api/matches/{id}/rounds/{n}/practice` | testes públicos, não vale ponto |
| POST | `/api/matches/{id}/rounds/{n}/submissions/repo`, `/practice/repo` | `{url}` do repositório |
| POST | `/api/matches/{id}/repo-check` | confere repositório, commit e arquivo principal |
| POST | `/api/matches/{id}/rounds/{n}/finish` | concluir a rodada |
| GET, POST | `/api/duels/{code}`, `/api/duels/{code}/join` | ver e aceitar um convite |
| GET | `/api/me/ratings` | o próprio rating |
| POST | `/api/reports` | relatar um problema |

## 15. Testes

```bash
cd backend && ./mvnw verify          # Windows: .\mvnw.cmd verify
cd frontend && npm test && npx vue-tsc --noEmit
```

- **Backend:** ~346 testes, com PostgreSQL real via Testcontainers e Docker de verdade nos testes de ataque.
- **Frontend:** 43 testes com Vitest, mais a checagem de tipos.
- **Rede de verdade:** `HttpRepoFetcherNetworkTest` busca no GitHub e no GitLab, mas só com
  `ARENA_NETWORK_TESTS=true`, para o CI não depender da internet.

| Critério | Teste |
|---|---|
| `reference/` faz 350/350 e `starter/` faz 0/350 | `KitEvaluationTest` |
| Mesma entrada 5× → saída idêntica | `KitEvaluationTest.mesmaSubmissao5VezesGeraResultadoIdentico` |
| 2 workers e 20 jobs: cada job exatamente uma vez | `JobQueueTest` |
| Worker morto no meio de um job → job retomado | `JobQueueTest` (com fencing) |
| Envio depois do prazo → `409` e `LATE` | `SubmissionTest` |
| Cronômetro independente do relógio do cliente | `serverClock.spec.ts` |
| Partida completa sem intervenção manual | `MatchFlowTest.partidaCompletaSemIntervencaoManual` |
| Duas sessões jogando o mesmo duelo | `DuelSseHttpTest` |
| Link de repositório malicioso recusado | `RepoRefTest` |

## 16. CI

O workflow [`ci.yml`](.github/workflows/ci.yml) roda a cada push na `main` e em todo pull request: build e testes do
backend, testes, tipos e build do frontend, a configuração de produção, a validação do kit pelo avaliador Python, a
checagem de que nenhum kit competitivo entrou no repositório e os **testes de ataque com gVisor instalado** (`ARENA_REQUIRE_SANDBOX=true` e
`ARENA_REQUIRE_GVISOR=true`: um ataque pulado vira falha). As permissões são só de leitura, porque um PR de fork roda
código de terceiros.

## 17. Variáveis de ambiente

| Variável | Padrão | Para que serve |
|---|---|---|
| `ARENA_DB_URL`, `ARENA_DB_USER`, `ARENA_DB_PASSWORD` | `localhost:5432/arena`, `arena`, `arena` | Conexão com o PostgreSQL |
| `ARENA_KITS_DIR` | `kits` | Pasta dos kits |
| `ARENA_DAILY_DIR` | `daily` | Pasta dos desafios diários gerados (fora do Git) |
| `ARENA_DAILY_SECRET` | vazio | Liga o bot dos desafios diários; nunca versione |
| `ARENA_INVITE_ONLY` | `false` (produção: `true`) | Cadastro só com convite |
| `ARENA_ROUND_DURATION_OVERRIDE` | vazio | Encurta as rodadas, só para demonstração |
| `ARENA_ZONE` | `America/Sao_Paulo` | Fuso dos desafios diários |
| `ARENA_SECURE_COOKIES` | `false` | Cookies `Secure` atrás de HTTPS |
| `ARENA_FORWARD_HEADERS` | `none` | Confiar nos headers do proxy (Caddy) |
| `ARENA_MANAGEMENT_ADDRESS`, `ARENA_MANAGEMENT_PORT` | `127.0.0.1`, `8082` | Métricas da API |
| `ARENA_WORKER_ID` | vazio | Nome do worker nos logs e no fencing |
| `ARENA_WORKER_METRICS_ADDRESS`, `ARENA_WORKER_METRICS_PORT` | `127.0.0.1`, `8081` | Métricas do worker |
| `ARENA_ALLOW_INSECURE_RUNTIME` | `false` | Roda sem gVisor; **só desenvolvimento** |
| `ARENA_REQUIRE_SANDBOX`, `ARENA_REQUIRE_GVISOR` | `false` | No CI, transformam teste pulado em falha |
| `ARENA_PYTHON` | `python` / `python3` | Python usado pelos testes |
| `ARENA_NETWORK_TESTS` | `false` | Liga os testes que acessam GitHub e GitLab |
| `VITE_API_TARGET` | `http://127.0.0.1:8080` | Para onde o Vite encaminha `/api` |
| `VITE_ALLOWED_HOSTS` | vazio | Hosts extras aceitos pelo Vite (túnel do piloto) |

## 18. Estrutura do repositório

```
.
├── ESPEC-ARENA.md          # especificação completa
├── docs/
│   ├── decisions/          # ADRs
│   ├── images/             # capturas do README
│   ├── beta.md · pilot.md · brand.md · security-review.md
├── backend/                # Maven multi-módulo (Java 21)
│   ├── arena-core/         # domínio puro
│   ├── arena-sandbox/      # runner Docker + gVisor e testes de ataque
│   ├── arena-daily/        # desafios diários: modelos, gerador e bot
│   ├── arena-cli/          # evaluate, score, validate
│   ├── arena-schema/       # migrações Flyway
│   ├── arena-api/          # Spring Boot
│   └── arena-worker/       # consome a fila e avalia no sandbox
├── frontend/               # Vue 3 + TypeScript + Vite + Pinia
├── sandbox/                # imagens do programa do jogador (python, node, java, php)
├── kits/
│   └── api-tarefas/        # kit de treino: kit.yaml, spec/, starter/, tests/, reference/
├── deploy/                 # produção: Caddy, Compose, systemd, backup, alertas, admin
├── observability/          # Prometheus + Grafana
├── tools/arena_local.py    # avaliador local em Python (o protótipo do harness)
└── docker-compose.yml      # PostgreSQL + API (o worker roda no host)
```

## 19. Limitações conhecidas

- **Ainda não publicado.** Faltam o servidor, o domínio e o piloto com devs ([`docs/beta.md`](docs/beta.md)).
- **Sem kit competitivo publicado**, então o rating ainda não muda em nenhuma partida real.
- **O repositório precisa ser público** durante a partida. O nome sugerido não é adivinhável, mas quem tiver o link
  vê o código. Para partidas com rating, a ADR 0032 precisa ser revista.
- **No Windows e no macOS não há gVisor**: o desenvolvimento local roda com `runc` e um aviso em cada avaliação.
- O GIF de uma partida inteira ainda não foi gravado.

## 20. Histórico do projeto

| Etapa | O que entrou |
|---|---|
| **0. Validação manual** | Kit `api-tarefas` e avaliador local em Python ([`docs/pilot.md`](docs/pilot.md)) |
| **1. Núcleo Java e CLI** | `arena-core` + `arena-cli`, pontuação exata ([ADR 0021](docs/decisions/0021-nucleo-java-bibliotecas-e-pontuacao-exata.md)) |
| **2. Sandbox isolado** | `arena-sandbox` e 11 testes de ataque com gVisor no CI ([ADR 0022](docs/decisions/0022-sandbox.md)) |
| **3. API, persistência e fila** | `arena-api`, `arena-worker` e Compose ([ADR 0024](docs/decisions/0024-api-persistencia-e-fila.md)) |
| **4. Partida contra o fantasma** | Agendador, placar, fantasmas, SSE e o frontend Vue ([ADR 0025](docs/decisions/0025-partida-solo-tempo-real-e-frontend.md)) |
| **5. Feedback e observabilidade** | Feedback por regras, métricas e Grafana ([ADR 0026](docs/decisions/0026-feedback-por-regras-e-observabilidade.md)) |
| **6. Duelo 1v1** | Convite, início sincronizado, W.O. e Glicko-2 ([ADR 0028](docs/decisions/0028-duelo-por-convite-e-rating.md)) |
| **7. Endurecimento** | Revisão de segurança, deploy e o nome Shipfight ([ADR 0029](docs/decisions/0029-endurecimento-e-nome.md)) |
| **Desafios diários** | 15 por dia em 5 linguagens, com bot ([ADR 0030](docs/decisions/0030-desafios-diarios-e-linguagens.md)) |
| **Beta** | Testar antes de enviar, concluir rodada, convites, conta, relatos e alertas ([ADR 0031](docs/decisions/0031-beta-pratica-conta-e-operacao.md)) |
| **Envio por repositório** | GitHub e GitLab, com o .zip como segunda opção ([ADR 0032](docs/decisions/0032-envio-por-repositorio.md)) |

## 21. Licença e contribuição

Código aberto sob [Apache-2.0](LICENSE). Veja [como contribuir](CONTRIBUTING.md) e a
[política de segurança](SECURITY.md).
