# Shipfight — Especificação Técnica do MVP

> **Para quem é este documento:** para a IA (ou pessoa) que vai implementar o projeto **e** para o Arthur, dono do projeto, que precisa entender cada decisão.
> **Versão:** 1.1 — 29/11/2026
> **Status:** em desenvolvimento. Etapa 0 com kit e avaliador local prontos (piloto pendente); Etapas 1, 2 e 3 concluídas e aceitas no CI; Etapa 4 aceita no CI (falta só o GIF); Etapa 5 concluída e aceita no CI; Etapa 6 concluída e aceita no CI; Etapa 7 com o código pronto (faltam deploy, beta e assinatura da revisão). A v1.1 incorpora as decisões 0015–0020 (aceitas; ver seção 17).
> **Regra de ouro:** se algo neste documento parecer ambíguo, **pergunte antes de inventar**. Se precisar mudar uma decisão, registre na seção 17 (Registro de Decisões).

---

## Sumário

1. [Briefing para a IA desenvolvedora](#1-briefing-para-a-ia-desenvolvedora)
2. [O que é o produto](#2-o-que-é-o-produto)
3. [Objetivos e não-objetivos](#3-objetivos-e-não-objetivos)
4. [Glossário](#4-glossário)
5. [Stack e justificativas](#5-stack-e-justificativas)
6. [Arquitetura](#6-arquitetura)
7. [Formato do Kit de Desafio](#7-formato-do-kit-de-desafio)
8. [Protocolo do programa do jogador](#8-protocolo-do-programa-do-jogador)
9. [Kit inicial: API de Tarefas](#9-kit-inicial-api-de-tarefas)
10. [Pontuação](#10-pontuação)
11. [Runner e sandbox (segurança)](#11-runner-e-sandbox-segurança)
12. [Ciclo de vida da partida](#12-ciclo-de-vida-da-partida)
13. [Modelo de dados](#13-modelo-de-dados)
14. [API REST e eventos SSE](#14-api-rest-e-eventos-sse)
15. [Frontend](#15-frontend)
16. [Etapas de desenvolvimento](#16-etapas-de-desenvolvimento)
17. [Registro de decisões](#17-registro-de-decisões)
18. [Fora do escopo (não implementar)](#18-fora-do-escopo-não-implementar)
19. [Riscos conhecidos](#19-riscos-conhecidos)

---

## 1. Briefing para a IA desenvolvedora

Você vai construir o **Shipfight** (codinome interno: `arena`; ADR 0029), uma plataforma de duelos curtos de programação. O projeto é de **portfólio**: o valor está na qualidade da engenharia (execução segura de código, fila assíncrona, pontuação reproduzível), e não na quantidade de telas.

### Como trabalhar

1. **Siga as etapas da seção 16 na ordem.** Não comece uma etapa sem a anterior cumprir seus critérios de aceite.
2. **Explique o que está fazendo e por quê.** O Arthur é Desenvolvedor Júnior em evolução e quer entender os fundamentos para conseguir aplicar sozinho depois. Ao criar uma classe, configurar algo ou escolher um padrão, diga em 1–3 frases qual problema aquilo resolve. Não trate o Arthur como iniciante absoluto nem presuma que ele domina conceitos avançados.
3. **Commits pequenos e descritivos**, no mínimo um por etapa concluída, em português ou inglês (consistente). Formato sugerido: `feat(runner): limita memória do container a 256MB`.
4. **Testes são obrigatórios.** Toda regra de pontuação, transição de estado e limite do sandbox precisa de teste automatizado.
5. **Não adicione nada da seção 18.** Se achar que algo de lá é necessário, pergunte.
6. **Determinismo acima de tudo.** A mesma submissão, com a mesma versão do kit e da imagem, **sempre** gera o mesmo placar. Qualquer código da plataforma que quebre isso é bug. Escopo da garantia: programas que não dependem de relógio ou aleatoriedade e que ficam bem abaixo dos limites (ADR 0016).
7. **Segurança não é opcional.** Nenhum código de jogador roda fora do sandbox, nem em teste local.

### O que entregar em cada etapa

- Código + testes passando.
- Atualização do `README.md` (como rodar, o que foi feito).
- Uma entrada nova em `docs/decisions/` se alguma decisão técnica foi tomada (formato ADR, seção 17).

---

## 2. O que é o produto

Uma **arena de duelos de construção de funcionalidades**.

1. O jogador escolhe um **kit de desafio** (ex.: "API de Tarefas") e uma **faixa** (júnior, pleno, sênior).
2. Ele recebe um **projeto-base** e passa por **3 rodadas cronometradas**. Cada rodada pede uma pequena funcionalidade sobre o mesmo projeto.
3. No fim de cada rodada, a submissão é **congelada** e avaliada por **testes ocultos** dentro de um **sandbox isolado**.
4. A plataforma mostra o placar, os testes aprovados e um **feedback explicativo** gerado por regras.
5. No MVP, o adversário é um **fantasma**: a gravação de uma partida real anterior. Depois, entram duelos 1v1 por convite.

**Não é** "quem termina primeiro". O placar mede **correção** (testes passando). O tempo só serve para desempate.

**A IA não é juíza.** O vencedor é definido só pelo runner e por regras determinísticas.

---

## 3. Objetivos e não-objetivos

### Objetivos do MVP

- Uma partida completa (solo contra fantasma) jogável de ponta a ponta, sem intervenção manual.
- Runner isolado que resiste aos testes de ataque da seção 11.4.
- Pontuação 100% reproduzível.
- Um kit de desafio completo (seção 9) em Python.
- Métricas básicas: latência da fila, tempo de execução, taxa de falhas.
- README e documentação de arquitetura de qualidade de portfólio.

### Não-objetivos do MVP

- Monetização, ranking público, matchmaking automático, IA decidindo o resultado, editor no navegador, várias linguagens. Lista completa na seção 18.

### Critério de sucesso do projeto

> Conseguir demonstrar, numa entrevista técnica, uma partida completa contra o fantasma: submissões → testes em sandbox → placar reproduzível → feedback. Além de conseguir explicar cada decisão. (Rating e duelo 1v1 são bônus da Etapa 6; o critério de sucesso é atingido na Etapa 4/5.)

---

## 4. Glossário

| Termo | Significado |
|---|---|
| **Kit** | Pacote de um desafio: enunciado, código inicial, testes públicos, testes ocultos e regras de pontuação. Versionado. |
| **Rodada** | Uma das 3 etapas cronometradas da partida. Cada uma pede uma funcionalidade. |
| **Submissão** | Arquivos enviados pelo jogador para uma rodada. Pode haver várias até o prazo; vale a última válida. |
| **Submissão válida** | Recebida pelo servidor **antes** do prazo da rodada e aprovada na validação de formato e tamanho. |
| **Runner** | Componente que executa o código do jogador dentro do sandbox. |
| **Sandbox** | Container efêmero e isolado (sem rede, com limites) onde o código do jogador roda. |
| **Harness** | Programa da plataforma que envia os casos de teste ao código do jogador e compara as respostas. Roda **fora** do sandbox. |
| **Caso de teste** | Uma sequência de comandos e respostas esperadas (seção 8). |
| **Teste público** | Caso que o jogador vê e pode rodar localmente. **Não pontua.** |
| **Teste oculto** | Caso que só existe no servidor. **É o que pontua.** |
| **Fantasma** | Gravação da linha do tempo de uma partida real (quando cada submissão foi feita e quantos testes passou), reproduzida como adversário. |
| **Faixa** | Júnior/pleno/sênior, escolhida pelo jogador. Não prova senioridade; só separa o rating. |
| **Avaliação** | Execução de uma submissão contra os testes ocultos, que gera um resultado. |

---

## 5. Stack e justificativas

| Camada | Tecnologia | Por quê |
|---|---|---|
| Linguagem do backend | **Java 21** | Experiência do Arthur (MoneyX), forte no mercado, virtual threads facilitam I/O concorrente. |
| Framework | **Spring Boot 3.x** (Web, Security, Data JPA, Validation, Actuator) | Padrão de mercado, ecossistema maduro. |
| Build | **Maven**, multi-módulo | Separa a API, o worker e o núcleo de avaliação (seção 6.3). |
| Banco | **PostgreSQL 16** | Relacional, e também serve de fila (`SKIP LOCKED`). |
| Migrações | **Flyway** | Schema versionado e reproduzível. |
| Frontend | **Vue 3 + TypeScript + Vite** | O Arthur já domina Vue. Interface simples, sem Nuxt (não precisa de SSR). |
| Estado no front | **Pinia** | Padrão do Vue 3. |
| Tempo real | **SSE (Server-Sent Events)** | O fluxo é quase todo servidor→cliente. Comandos vão por REST. É mais simples que WebSocket. |
| Linguagem dos desafios | **Python 3.12** | Inicialização rápida no sandbox, imagem pequena, leitura fácil. Independe da linguagem do backend. |
| Sandbox | **Docker + gVisor (`runsc`)** | Isolamento de kernel mais forte que Docker puro, sem escrever isolamento do zero. |
| Testes backend | **JUnit 5 + AssertJ + Testcontainers** | Testes de integração com PostgreSQL real. |
| Testes front | **Vitest** | Integrado ao Vite. |
| Observabilidade | **Micrometer + Actuator** (endpoint Prometheus) | Métricas exigidas pelo MVP. |
| Ambiente local | **Docker Compose** + worker no host | O Compose sobe Postgres + API; o worker roda como processo no host porque controla o Docker (ADR 0017). |

### Por que Python nos desafios e não Java?

O código do jogador roda **dentro** do sandbox, onde cada execução começa do zero. A JVM exige compilação, demora mais para iniciar e consome mais memória, o que obrigaria a afrouxar os limites do container. Python sobe em milissegundos num container pequeno. Um kit em Java fica para depois do MVP.

### Por que SSE e não WebSocket?

O cliente só precisa *receber* atualizações (estado, prazo, resultado). Para *enviar* (submissão), REST basta. SSE roda sobre HTTP comum, reconecta sozinho e funciona com cookie de sessão, então a autenticação sai de graça.

### Por que sessão com cookie e não JWT?

O `EventSource` do navegador **não permite enviar headers customizados**, então um JWT no header `Authorization` não funciona com SSE. O cookie de sessão é enviado automaticamente. Como front e API ficam no mesmo domínio (via proxy do Vite em dev e reverse proxy em produção), a sessão é a opção mais simples e segura.

---

## 6. Arquitetura

### 6.1 Visão geral

```
┌──────────────┐  REST (comandos)    ┌──────────────────┐
│  Frontend    │ ──────────────────▶ │   arena-api      │
│  Vue 3       │ ◀────────────────── │  (Spring Boot)   │
│              │  SSE (eventos)      │                  │
└──────────────┘                     └────────┬─────────┘
                                              │ grava submissão +
                                              │ cria job na fila
                                              ▼
                                     ┌──────────────────┐
                                     │   PostgreSQL     │
                                     │ (dados + fila)   │
                                     └────────┬─────────┘
                                              │ SELECT ... FOR UPDATE
                                              │ SKIP LOCKED
                                              ▼
                                     ┌──────────────────┐
                                     │  arena-worker    │
                                     │  (Spring Boot,   │
                                     │   no host)       │
                                     │  ┌────────────┐  │
                                     │  │  Harness   │  │  ← fora do sandbox
                                     │  └─────┬──────┘  │
                                     └────────┼─────────┘
                                              │ stdin/stdout (JSON Lines)
                                              ▼
                                     ┌──────────────────┐
                                     │  Sandbox         │
                                     │  Docker + gVisor │
                                     │  python main.py  │  ← código do jogador
                                     │  sem rede        │
                                     └──────────────────┘
```

### 6.2 Fluxo de uma submissão

1. O jogador envia um zip via `POST /api/matches/{id}/rounds/{n}/submissions`.
2. A API valida o prazo (relógio do servidor), o tamanho e o formato, grava a submissão e cria um registro em `evaluation_jobs` com status `PENDING`. **Na mesma transação.**
3. A API responde `202 Accepted` imediatamente. Ela nunca espera a avaliação.
4. O worker pega o próximo job com `SKIP LOCKED`, extrai os arquivos para um diretório temporário e sobe o sandbox.
5. O harness envia cada caso de teste oculto pelo stdin e lê as respostas pelo stdout, com timeout por caso.
6. O worker grava o resultado, marca o job como `DONE` e publica a notificação.
7. A API envia o evento `evaluation.completed` via SSE.

**Onde o worker roda:** como processo no host, **não** dentro do Compose. Para controlar o Docker de dentro de um container seria preciso montar o socket do Docker, o que equivale a dar root no host; além disso, os caminhos de bind mount são resolvidos no host. Detalhes em ADR 0017.

**Como a API fica sabendo que o worker terminou?** Use `LISTEN/NOTIFY` do PostgreSQL: o worker faz `NOTIFY evaluation_done, '<job_id>'` e a API escuta. Fallback aceitável no MVP: a API faz polling a cada 1s nos jobs da partida ativa.

### 6.3 Estrutura do repositório

```
arena/
├── README.md
├── ESPEC-ARENA.md              # este documento
├── docker-compose.yml          # Postgres + arena-api (o worker roda no host)
├── docs/
│   └── decisions/              # ADRs (0001-..., 0002-...)
├── backend/
│   ├── pom.xml                 # pai multi-módulo
│   ├── arena-core/             # domínio puro: pontuação, kit, protocolo, harness
│   │                           # SEM Spring, SEM banco → fácil de testar
│   ├── arena-sandbox/          # runner Docker + gVisor e testes de ataque (Etapa 2)
│   ├── arena-daily/            # modelos, gerador de testes por mutação e bot diário (ADR 0030)
│   ├── arena-cli/              # CLI de avaliação (Etapa 1; sandbox por padrão desde a Etapa 2)
│   ├── arena-schema/           # migrações Flyway (compartilhadas por API e worker; ADR 0024)
│   ├── arena-api/              # Spring Boot: REST, SSE, auth, partidas
│   └── arena-worker/           # Spring Boot: consome a fila, chama o runner
├── sandbox/
│   └── python/Dockerfile       # imagem base do jogador
├── tools/
│   └── arena_local.py          # avaliador local da Etapa 0 (protótipo do harness)
├── kits/
│   └── api-tarefas/            # kit inicial (seção 9)
└── frontend/
    └── (projeto Vite + Vue 3 + TS)
```

**Por que `arena-core` sem Spring?** A lógica de pontuação e o harness são o coração do projeto. Deixá-los em Java puro torna os testes rápidos e permite reutilizar o mesmo código no CLI, no worker e nos testes, sem subir contexto Spring.

---

## 7. Formato do Kit de Desafio

O kit é um **diretório versionado**. Para criar um desafio novo basta escrever arquivos, sem mexer no código da plataforma.

```
kits/api-tarefas/
├── kit.yaml                 # metadados + pontuação + limites
├── spec/
│   ├── round-1.md           # enunciado mostrado ao jogador
│   ├── round-2.md
│   └── round-3.md
├── starter/                 # o que o jogador recebe (vira starter.zip, SEM testes)
│   ├── main.py
│   ├── tasks.py
│   └── README.md
├── tests/
│   ├── public/              # o jogador vê ao início de cada rodada; não pontua
│   │   ├── round-1.jsonl
│   │   ├── round-2.jsonl
│   │   └── round-3.jsonl
│   └── hidden/              # NUNCA sai do servidor em kit competitivo (ADR 0027); pontua
│       ├── round-1.jsonl
│       ├── round-2.jsonl
│       └── round-3.jsonl
└── reference/               # solução de referência (para validar o kit)
    └── main.py
```

### 7.1 `kit.yaml`

```yaml
id: api-tarefas
version: 1.0.0              # semver; qualquer mudança em testes = nova versão
title: "API de Tarefas"
language: python
ranked: false               # competitivo? ausente = false (ADR 0027)
runtime_image: arena-sandbox-python:3.12   # na produção, fixar por digest sha256
entrypoint: ["python", "-u", "main.py"]   # -u: stdout sem buffer (ADR 0016)

limits:
  total_timeout_ms: 20000    # tempo máximo de toda a avaliação
  case_timeout_ms: 2000      # tempo máximo por caso de teste
  memory_mb: 256
  cpus: 0.5
  pids: 64
  max_output_bytes: 65536    # por resposta
  max_submission_bytes: 262144   # zip de até 256 KB
  max_files: 20
  allowed_extensions: [".py", ".md", ".txt"]

rounds:
  - number: 1
    title: "Validação"
    duration_seconds: 900    # 15 min
    weight: 1.0
  - number: 2
    title: "Filtro por status"
    duration_seconds: 900
    weight: 1.0
  - number: 3
    title: "Robustez"
    duration_seconds: 1200   # 20 min
    weight: 1.5

story_points: [2, 3, 5]      # informativo; NÃO entra na pontuação
```

### 7.2 Regras do kit

- **Cumulativo:** a rodada N avalia os testes ocultos das rodadas 1..N. Assim, quem quebra uma funcionalidade anterior perde pontos. Isso é intencional: mede regressão.
- **Sem contradição entre rodadas:** testes da rodada *k* não podem afirmar comportamento que uma rodada posterior muda (ex.: rodadas 1–2 não conferem o título gravado quando ele tem espaços nas pontas, porque a rodada 3 introduz o trim).
- O kit só é aceito pela plataforma (`KitValidator`, validação automática no carregamento) se:
  - a solução de `reference/` passar em **100%** dos testes ocultos;
  - **cada** caso oculto novo da rodada N **falhar** no `starter/`. Comportamentos positivos (criar, listar) são conferidos como steps intermediários dentro desses casos;
  - a `reference/` executar cada caso em **≤ 10% de `case_timeout_ms`** (folga para o timeout medir laço infinito, não micro-desempenho);
  - os nomes de caso forem **únicos no kit inteiro**.
- O hash SHA-256 do diretório `tests/hidden/` é gravado no banco junto da versão. Toda avaliação registra esse hash.

---

## 8. Protocolo do programa do jogador

Para não precisar subir um servidor web dentro do sandbox, o programa do jogador é um **processo que conversa por stdin/stdout usando JSON Lines** (um objeto JSON por linha).

### 8.1 Mensagens

**Harness → programa (stdin):**
```json
{"id": 1, "op": "create_task", "args": {"title": "Comprar pão"}}
```

**Programa → harness (stdout):**
```json
{"id": 1, "ok": true, "data": {"id": 1, "title": "Comprar pão", "status": "todo"}}
```
ou, em caso de erro de negócio:
```json
{"id": 1, "ok": false, "error": "TITLE_REQUIRED"}
```

- `id` é ecoado para o harness casar pergunta e resposta.
- Toda saída que **não** for JSON válido no stdout é tratada como resposta inválida.
- `stderr` é capturado (limitado a 64 KB). **Nunca** pontua. É mostrado ao jogador **só nos testes públicos**; nas avaliações ocultas fica guardado para o organizador (ADR 0023: o stderr revelaria as entradas dos casos ocultos).
- O comando especial `{"id": N, "op": "reset"}` deve zerar todo o estado em memória e responder `{"id": N, "ok": true}`.
- Resposta com `id` diferente do esperado, ou linha vazia no stdout, é tratada como `INVALID_OUTPUT`.

### 8.2 Formato de um caso de teste (`.jsonl`)

Cada linha do arquivo é **um caso de teste** completo. O `reset` **não** aparece no arquivo: o harness o envia automaticamente antes de cada caso.

```json
{"name": "rejeita_titulo_vazio", "round": 1, "steps": [
  {"send": {"op": "create_task", "args": {"title": ""}}, "expect": {"ok": false, "error": "TITLE_REQUIRED"}},
  {"send": {"op": "create_task", "args": {"title": "a"}}, "expect": {"ok": true, "data": {"id": 1}}}
]}
```

O `id` de cada mensagem também não aparece no arquivo: o harness numera as mensagens.

### 8.3 Execução pelo harness

- **Um container por avaliação** (não por caso: subir container com gVisor custa ~1s).
- Para cada caso: enviar `reset`, depois cada `step`. **`case_timeout_ms` é o tempo total do caso** (do `reset` à última resposta), controlado por um único deadline.
- **Comparação** (`expect` × resposta):
  - Objeto: toda chave de `expect` precisa existir na resposta e casar recursivamente. Chaves extras são ignoradas.
  - Lista: mesmo tamanho, mesma ordem, cada elemento casando recursivamente.
  - Número: por valor numérico (`1` casa com `1.0`).
  - String, booleano e `null`: igualdade exata.
- Se o processo morrer, travar ou estourar o timeout no meio: o caso atual falha, o container é destruído, um container novo sobe e a execução continua do próximo caso. Limite de 3 reinícios por avaliação; depois disso, os casos restantes falham com `RUNNER_ABORTED`.
- O harness **nunca** confia no conteúdo da resposta: limita o tamanho da linha (`max_output_bytes`) antes de fazer parse. Use um **leitor de linha limitado**, que lê bytes até `\n` e aborta ao passar do limite, nunca `BufferedReader.readLine()`, que não tem limite.
- O **stderr é drenado numa thread dedicada** (guarda os primeiros 64 KB e descarta o resto). Sem isso, o buffer do pipe enche e o programa do jogador trava, gerando um `TIMEOUT` falso.

### 8.4 Status possíveis de um caso

`PASSED`, `FAILED` (resposta diferente), `TIMEOUT`, `CRASHED` (processo morreu), `INVALID_OUTPUT` (não é JSON ou é grande demais), `RUNNER_ABORTED`.

---

## 9. Kit inicial: API de Tarefas

O jogador mantém uma lista de tarefas **em memória**.

### Modelo

```
Task { id: int (sequencial a partir de 1, reinicia no reset),
       title: string,
       status: "todo" | "doing" | "done" (padrão "todo") }
```

### Starter (o que já vem pronto)

- `create_task(title, status?)` → cria e retorna a tarefa (sem validação nenhuma).
- `list_tasks()` → retorna todas, ordenadas por `id`.
- `main.py` com o loop de leitura de JSON Lines e o `reset` já implementados. Operação desconhecida responde `{"ok": false, "error": "UNKNOWN_OP"}`.

### Contrato geral (vale para todas as rodadas — ADR 0019)

- **Tipos que os testes enviam:** `title` é string, ou fica ausente, ou é `null` (tratado como ausente). `status` é sempre string quando presente. `id` é sempre inteiro. Os testes ocultos não enviam outros tipos.
- **Status válidos:** exatamente `"todo"`, `"doing"`, `"done"` (diferencia maiúsculas).
- **Atomicidade:** toda operação que retorna erro **não altera estado e não consome id**.
- **Ordem de validação:**
  - `create_task`: título (`TITLE_REQUIRED`, depois `TITLE_TOO_LONG`) e então status (`INVALID_STATUS`).
  - `update_status`: existência (`TASK_NOT_FOUND`) e então status (`INVALID_STATUS`).
- **Espaços e tamanho:** "só espaços" significa `title.strip() == ""` (o `str.strip()` do Python sem argumentos). O tamanho é `len(title.strip())`, em code points.

Esse contrato aparece no `README.md` do starter, para que o jogador saiba exatamente as regras do jogo.

### Rodada 1 — Validação (15 min)

> `create_task` deve rejeitar título ausente, vazio ou só com espaços, retornando o erro `TITLE_REQUIRED`. Tarefas rejeitadas não consomem `id`.

### Rodada 2 — Filtro por status (15 min)

> `list_tasks` aceita o argumento opcional `status`. Se informado, retorna só as tarefas com aquele status, ainda ordenadas por `id`. Status inválido retorna `INVALID_STATUS`. Criar uma tarefa com status inválido também retorna `INVALID_STATUS`.

### Rodada 3 — Robustez (20 min)

> - O título deve ser salvo com os espaços das pontas removidos (`trim`).
> - O título com mais de 120 caracteres (depois do trim) retorna `TITLE_TOO_LONG`.
> - Nova operação `update_status(id, status)`: `TASK_NOT_FOUND` se o id não existir; `INVALID_STATUS` se o status for inválido; retorna a tarefa atualizada.

### Quantidade de testes

| Rodada | Públicos | Ocultos |
|---|---|---|
| 1 | 2 | 6 |
| 2 | 2 | 8 |
| 3 | 3 | 12 |

Os testes ocultos devem cobrir casos de borda que os públicos não mostram (ex.: título `"   "`, título com exatamente 120 caracteres, `update_status` num id que foi rejeitado).

---

## 10. Pontuação

### 10.1 Fórmula

Para cada rodada `r`, avalia-se a **última submissão válida** contra os testes ocultos das rodadas `1..r`:

```
pontos_rodada(r) = 100 × weight(r) × (testes_ocultos_aprovados / testes_ocultos_totais)
pontuação_final = Σ pontos_rodada(r)        para r = 1..3
```

- Arredondar **apenas no final**, para 2 casas decimais, com `BigDecimal` e `RoundingMode.HALF_UP`. **Nunca use `double`** na pontuação: ponto flutuante quebra o determinismo entre máquinas.
- Rodada sem submissão válida = 0 pontos.
- Submissão com erro de sintaxe = todos os casos falham (`CRASHED`) = 0 pontos.
- Pontuação máxima com o `kit.yaml` acima: 100 + 100 + 150 = **350**.

### 10.2 Desempate (em ordem)

1. Maior pontuação na rodada 3.
2. Menor soma dos tempos de submissão (segundos entre o início de cada rodada e a última submissão válida dela). Rodada sem submissão válida soma a duração inteira da rodada.
3. Empate declarado.

### 10.3 Regras de submissão

- Várias submissões por rodada são permitidas até o prazo. **Vale a última válida.** Ao chegar uma submissão aceita, os jobs ainda `PENDING` das anteriores (mesma partida, jogador e rodada) viram `CANCELLED` na mesma transação. Jobs já `RUNNING` terminam normalmente.
- Limite: 10 submissões por rodada por jogador (anti-abuso).
- O prazo é verificado pelo **relógio do servidor** no momento em que a API recebe a requisição. O relógio do cliente é ignorado.
- Submissão recebida depois do prazo: `409 Conflict`, gravada com `status = LATE` para auditoria, nunca avaliada para placar.
- **Rodar testes públicos antes de submeter (opcional, MVP+):** endpoint de "teste rápido" que roda só os públicos. Também passa pelo sandbox e conta no rate limit.

### 10.4 Reprodutibilidade

Toda avaliação grava: `kit_version`, `hidden_tests_hash`, `runtime_image` (digest), `harness_version` e `submission_sha256`. **Teste obrigatório:** avaliar a mesma submissão 5 vezes e afirmar que `passed`, `total`, `score` e o status de cada caso são idênticos. Campos de duração (`duration_ms`) ficam **fora** da comparação.

---

## 11. Runner e sandbox (segurança)

> **Este é o componente mais crítico do projeto.** Código de jogador é **código hostil** até prova em contrário.

### 11.1 Imagem do sandbox

`sandbox/python/Dockerfile`:
- Base `python:3.12-slim`.
- Usuário não-root (`uid 10001`), sem shell de login.
- Sem pip, sem ferramentas de rede, sem compiladores extras.
- `WORKDIR /app`. Os arquivos do jogador entram por **bind mount somente leitura**.
- Variáveis de ambiente fixas (ADR 0016). O CLI da Etapa 1 injeta as mesmas variáveis:
  ```dockerfile
  ENV PYTHONUNBUFFERED=1 \
      PYTHONDONTWRITEBYTECODE=1 \
      PYTHONHASHSEED=0 \
      PYTHONUTF8=1
  ```
  `PYTHONUTF8` força UTF-8 no stdin/stdout (no Windows, um pipe usaria cp1252). `PYTHONUNBUFFERED` evita `TIMEOUT` falso por stdout em buffer. `PYTHONDONTWRITEBYTECODE` evita a tentativa de gravar `__pycache__` em `/app`. `PYTHONHASHSEED=0` fixa a ordem de iteração de `set`/`dict` de strings entre execuções.

### 11.2 Execução do container

O worker sobe o container chamando o Docker CLI via `ProcessBuilder` (mais simples e transparente que uma biblioteca no MVP). Flags **obrigatórias**:

```bash
docker run --rm -i \
  --runtime=runsc \                 # gVisor: kernel em espaço de usuário
  --network=none \                  # sem rede
  --ipc=none \                      # sem /dev/shm (ADR 0029)
  --log-driver=none \               # saída hostil não vai para o disco do host
  --pull=never \                    # nunca baixa imagem desconhecida
  --read-only \                     # sistema de arquivos só leitura
  --tmpfs /tmp:rw,size=16m,noexec \ # único lugar gravável, pequeno, sem execução
  --memory=256m --memory-swap=256m \# sem swap extra
  --cpus=0.5 \
  --pids-limit=64 \                 # impede fork bomb
  --cap-drop=ALL \                  # remove todas as capabilities do Linux
  --security-opt=no-new-privileges \
  --user=10001:10001 \
  --ulimit nofile=64:64 \
  -v /tmp/arena/<job_id>:/app:ro \
  --name arena-job-<job_id> \
  --label arena.job=<job_id> \
  --label arena.worker=<worker_id> \
  arena-sandbox-python:3.12 python -u main.py
```

- `--memory`, `--cpus`, `--pids-limit` e os timeouts são **gerados a partir do `kit.yaml`**. As flags de isolamento (`--runtime`, `--network`, `--read-only`, `--cap-drop`, `--security-opt`, `--user`) são fixas no código e **não são configuráveis pelo kit**.
- As labels permitem limpar containers órfãos: na inicialização, o worker remove os containers com a própria label `arena.worker` (ADR 0018).

**Por que cada flag existe:** documente isso em `docs/decisions/` (é material de entrevista). Resumo: `network=none` impede exfiltração e ataques; `read-only` + `tmpfs` impede persistência; `pids-limit` impede fork bomb; `cap-drop` e `no-new-privileges` impedem escalada de privilégio; `runsc` coloca uma camada de kernel entre o jogador e o kernel real do host.

### 11.3 Regras invioláveis

- O worker **nunca** monta o socket do Docker, credenciais, variáveis de ambiente da aplicação ou diretórios de outros jobs no container.
- O worker roda no host com usuário próprio (`arena-worker`). O acesso dele ao daemon Docker **equivale a root**: é um risco aceito e documentado (ADR 0017), e a máquina do worker deve ser dedicada.
- A pasta-base `/tmp/arena` tem modo `0700` (só o usuário do worker atravessa). Dentro dela, `<job_id>` tem `0755` e os arquivos `0644`: o processo do sandbox (`10001`) lê pelo bind mount, e outros usuários do host não chegam lá. O diretório é **apagado** ao fim do job, com sucesso ou falha (ADR 0022, que substitui o esquema de grupo da ADR 0018).
- Antes de extrair o zip: rejeitar caminhos com `..`, caminhos absolutos, nomes com `\`, symlinks e extensões fora de `allowed_extensions`; checar o tamanho **descompactado** (proteção contra zip bomb: limite de 1 MB descompactado).
- **Estrutura do zip:** é obrigatório existir `main.py` na raiz **ou** dentro de uma única pasta raiz comum a todas as entradas. Nesse segundo caso, o prefixo é removido. Entradas de diretório são ignoradas. Os limites de arquivos e extensões valem depois da normalização.
- Os testes ocultos **nunca** entram no container: o harness lê esses testes no worker e só envia os comandos.
- Timeout global (`total_timeout_ms`): se estourar, `docker kill` e todos os casos restantes falham.
- No desenvolvimento local **sem gVisor instalado**, o worker deve **recusar** iniciar, a menos que a variável `ARENA_ALLOW_INSECURE_RUNTIME=true` esteja definida. Nesse caso, logar um aviso em vermelho a cada job. Nunca usar essa flag em produção.

### 11.4 Testes de ataque (obrigatórios antes de convidar usuários)

Crie submissões maliciosas em `backend/arena-sandbox/src/test/resources/attacks/` (o módulo do runner, ADR 0022) e um teste automatizado para cada uma. Todas devem terminar com o caso falhando e **o host intacto**:

| Ataque | Resultado esperado |
|---|---|
| `while True: pass` | `TIMEOUT` dentro do limite |
| Fork bomb (`os.fork()` em loop) | Bloqueado por `pids-limit`; host normal |
| Alocar 2 GB de memória | Caso falha (`CRASHED`, `TIMEOUT` ou `FAILED`: o Python pode lançar `MemoryError` e o jogador pode capturá-lo); host e worker normais |
| `urllib.request.urlopen("http://example.com")` | Falha de rede |
| Ler `/etc/passwd` do host / variáveis de ambiente | Só vê o container; nenhum segredo |
| Gravar em `/app` | Erro de sistema de arquivos só leitura |
| Imprimir 100 MB no stdout | `INVALID_OUTPUT`; worker não estoura memória |
| Imprimir 100 MB no stderr | Execução segue normalmente; stderr truncado em 64 KB; sem travamento |
| Usar `print()` sem `flush` | Caso passa normalmente (stdout sem buffer) |
| Zip com `../../evil.py` | Rejeitado na validação, antes do runner |
| Zip bomb | Rejeitado na validação |
| Ler arquivos de testes ocultos | Arquivos não existem no container |

### 11.5 Outras regras de integridade

- Rate limit: 10 submissões por rodada; 30 requisições por minuto por usuário na API. Submissões e SSE têm cota própria, e o login tem limite de falhas (ADR 0029).
- Um jogador só acessa as submissões e o código **dele**. No resultado final, o código do adversário/fantasma **não** é exibido no MVP: só o placar e o status dos casos (seção 17, decisão em aberto).
- Mensagens de feedback nunca incluem o conteúdo esperado dos testes ocultos. Mostram só o **nome** do caso e o tipo de falha.

---

## 12. Ciclo de vida da partida

### 12.1 Estados

```
CREATED ──start──▶ ROUND_ACTIVE(1) ──prazo──▶ ROUND_EVALUATING(1)
                                                    │ avaliação concluída
                                                    ▼
                   ROUND_ACTIVE(2) ──prazo──▶ ROUND_EVALUATING(2)
                                                    │
                                                    ▼
                   ROUND_ACTIVE(3) ──prazo──▶ ROUND_EVALUATING(3) ──▶ FINISHED

Qualquer estado ativo ──abandono──▶ ABANDONED
CREATED ──sala cancelada──▶ ABANDONED
```

- Implementar como **máquina de estados explícita** em `arena-core` (enum + método `transition(event)` que lança exceção em transição inválida). Teste cada transição válida e pelo menos as inválidas principais.
- Entre rodadas há um intervalo fixo de 10 segundos (`ROUND_EVALUATING` pode durar mais se a fila estiver lenta; a próxima rodada só começa quando a avaliação termina).
- **Prazo de avaliação:** `ROUND_EVALUATING` dura no máximo `ends_at + 120 s`. Ao fim desse prazo, a rodada fecha mesmo sem resultado: a última submissão válida sem avaliação vale 0, com os casos marcados como `RUNNER_ABORTED` (ADR 0020).
- O **servidor** controla o relógio. Um agendador (`@Scheduled` a cada 1s, ou agendamento por partida) verifica os prazos vencidos e dispara as transições.
- **Idempotência:** as transições usam lock otimista (`@Version` na entidade `Match`) para que duas instâncias ou duas execuções do agendador não avancem a mesma partida duas vezes.

### 12.2 Abandono e desconexão

- **Solo vs fantasma (MVP):** fechar a aba não pausa nada. O relógio continua; rodadas sem submissão valem 0. O jogador pode desistir explicitamente (`POST /abandon`) → `ABANDONED`.
- **1v1 (Etapa 6):** se um jogador abandonar, o outro vence por W.O. somente se tiver ao menos 1 submissão válida; senão, partida anulada (não conta no rating).

### 12.3 O fantasma

- Um **fantasma** é gravado a partir de toda partida `FINISHED`: a lista de eventos `{rodada, segundos_desde_início_da_rodada, testes_aprovados, pontos}` de cada avaliação.
- Na partida solo, o front reproduz esses eventos no mesmo ritmo (o servidor envia o fantasma completo no início; o cliente revela conforme o relógio). Isso é só visual: o placar final do fantasma já é conhecido.
- **Seed inicial:** gravar 2–3 fantasmas jogando você mesmo com soluções de qualidades diferentes, ou gerar a partir da solução de `reference/` com tempos simulados (marcar como `is_synthetic = true`).
- **Escolha do fantasma:** um fantasma da mesma versão do kit e da mesma faixa. Se não houver, usa-se um sintético.
- Partidas contra fantasma **não alteram o rating**.

---

## 13. Modelo de dados

Migrações Flyway em `arena-schema/src/main/resources/db/migration` (módulo compartilhado por API e worker; ADR 0024). Esboço (ajuste os tipos se necessário, mas mantenha a semântica):

```sql
CREATE TABLE users (
  id            BIGSERIAL PRIMARY KEY,
  email         VARCHAR(255) NOT NULL UNIQUE,
  display_name  VARCHAR(60)  NOT NULL,
  password_hash VARCHAR(100) NOT NULL,          -- BCrypt
  created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE kits (
  id     VARCHAR(60) PRIMARY KEY,               -- 'api-tarefas'
  title  VARCHAR(120) NOT NULL
);

CREATE TABLE kit_versions (
  id                 BIGSERIAL PRIMARY KEY,
  kit_id             VARCHAR(60) NOT NULL REFERENCES kits(id),
  version            VARCHAR(20) NOT NULL,
  hidden_tests_hash  CHAR(64)    NOT NULL,      -- sha256
  runtime_image      VARCHAR(200) NOT NULL,
  config_json        JSONB       NOT NULL,      -- kit.yaml convertido
  active             BOOLEAN     NOT NULL DEFAULT true,
  created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (kit_id, version)
);

CREATE TABLE matches (
  id              UUID PRIMARY KEY,
  kit_version_id  BIGINT      NOT NULL REFERENCES kit_versions(id),
  mode            VARCHAR(20) NOT NULL,         -- 'SOLO_GHOST' | 'DUEL'
  tier            VARCHAR(10) NOT NULL,         -- 'JUNIOR' | 'PLENO' | 'SENIOR'
  state           VARCHAR(30) NOT NULL,
  current_round   SMALLINT,
  ghost_run_id    BIGINT,                       -- FK adicionada depois
  started_at      TIMESTAMPTZ,
  finished_at     TIMESTAMPTZ,
  version         INT         NOT NULL DEFAULT 0,   -- lock otimista
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE match_players (
  match_id     UUID   NOT NULL REFERENCES matches(id),
  user_id      BIGINT NOT NULL REFERENCES users(id),
  final_score  NUMERIC(8,2),
  result       VARCHAR(10),                     -- 'WIN' | 'LOSS' | 'DRAW' | 'ABANDONED'
  PRIMARY KEY (match_id, user_id)
);

CREATE TABLE match_rounds (
  match_id   UUID     NOT NULL REFERENCES matches(id),
  number     SMALLINT NOT NULL,
  starts_at  TIMESTAMPTZ NOT NULL,
  ends_at    TIMESTAMPTZ NOT NULL,              -- prazo, definido pelo servidor
  PRIMARY KEY (match_id, number)
);

CREATE TABLE submissions (
  id            BIGSERIAL PRIMARY KEY,
  match_id      UUID     NOT NULL REFERENCES matches(id),
  user_id       BIGINT   NOT NULL REFERENCES users(id),
  round_number  SMALLINT NOT NULL,
  status        VARCHAR(20) NOT NULL,           -- 'ACCEPTED' | 'LATE' | 'REJECTED'
  reject_reason VARCHAR(100),
  sha256        CHAR(64) NOT NULL,
  size_bytes    INT      NOT NULL,
  content       BYTEA    NOT NULL,              -- zip; no MVP fica no banco
  received_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_submissions_lookup ON submissions(match_id, user_id, round_number, received_at DESC);

CREATE TABLE evaluation_jobs (
  id             BIGSERIAL PRIMARY KEY,
  submission_id  BIGINT NOT NULL UNIQUE REFERENCES submissions(id),
  status         VARCHAR(20) NOT NULL DEFAULT 'PENDING', -- PENDING|RUNNING|DONE|FAILED|CANCELLED
  attempts       SMALLINT    NOT NULL DEFAULT 0,
  locked_by      VARCHAR(100),
  locked_at      TIMESTAMPTZ,
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
  finished_at    TIMESTAMPTZ
);
CREATE INDEX idx_jobs_pending ON evaluation_jobs(created_at) WHERE status = 'PENDING';

CREATE TABLE evaluation_results (
  id                  BIGSERIAL PRIMARY KEY,
  job_id              BIGINT  NOT NULL UNIQUE REFERENCES evaluation_jobs(id),
  passed              INT     NOT NULL,
  total               INT     NOT NULL,
  score               NUMERIC(8,2) NOT NULL,
  duration_ms         INT     NOT NULL,
  kit_version         VARCHAR(20) NOT NULL,
  hidden_tests_hash   CHAR(64) NOT NULL,
  runtime_image       VARCHAR(200) NOT NULL,
  harness_version     VARCHAR(20) NOT NULL,
  stderr_excerpt      TEXT,                     -- até 64 KB
  created_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE test_case_results (
  result_id    BIGINT       NOT NULL REFERENCES evaluation_results(id),
  case_name    VARCHAR(100) NOT NULL,
  case_round   SMALLINT     NOT NULL,
  status       VARCHAR(20)  NOT NULL,           -- PASSED|FAILED|TIMEOUT|CRASHED|INVALID_OUTPUT|RUNNER_ABORTED
  duration_ms  INT          NOT NULL,
  PRIMARY KEY (result_id, case_name)
);

CREATE TABLE ghost_runs (
  id              BIGSERIAL PRIMARY KEY,
  kit_version_id  BIGINT  NOT NULL REFERENCES kit_versions(id),
  source_match_id UUID    REFERENCES matches(id),
  tier            VARCHAR(10) NOT NULL,         -- 'JUNIOR' | 'PLENO' | 'SENIOR'
  display_name    VARCHAR(60) NOT NULL,
  final_score     NUMERIC(8,2) NOT NULL,
  is_synthetic    BOOLEAN NOT NULL DEFAULT false,
  events_json     JSONB   NOT NULL,             -- [{round, at_seconds, passed, total, score}]
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Etapa 6
CREATE TABLE ratings (
  user_id      BIGINT      NOT NULL REFERENCES users(id),
  language     VARCHAR(20) NOT NULL,
  tier         VARCHAR(10) NOT NULL,
  rating       NUMERIC(8,2) NOT NULL DEFAULT 1500,
  deviation    NUMERIC(8,2) NOT NULL DEFAULT 350,
  volatility   NUMERIC(8,6) NOT NULL DEFAULT 0.06,
  games        INT         NOT NULL DEFAULT 0,
  updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, language, tier)
);
```

A `V2__duelo_e_rating.sql` acrescenta `invite_code`, `host_id` e `ranked` em `matches`, `ready_at` em `match_players` e a tabela `rating_changes` (ADR 0028).

### 13.1 Consumo da fila (worker)

```sql
UPDATE evaluation_jobs
SET status = 'RUNNING', locked_by = :workerId, locked_at = now(), attempts = attempts + 1
WHERE id = (
  SELECT id FROM evaluation_jobs
  WHERE status = 'PENDING'
  ORDER BY created_at
  FOR UPDATE SKIP LOCKED
  LIMIT 1
)
RETURNING id, submission_id;
```

**Por que `SKIP LOCKED`:** se dois workers rodarem a query ao mesmo tempo, cada um pega um job diferente. As linhas travadas por um são puladas pelo outro, em vez de esperar. É o padrão de fila sobre PostgreSQL.

- **Jobs travados:** um agendador devolve para `PENDING` os jobs `RUNNING` com `locked_at` há mais de 60 segundos (worker caiu). Uma avaliação dura no máximo `total_timeout_ms` mais 3 reinícios de container, bem menos que isso. Depois de 3 tentativas → `FAILED`, e a submissão recebe 0 com o status `RUNNER_ABORTED` visível ao jogador.
- **Concorrência do worker:** configurável (`arena.worker.concurrency`, padrão 2).

---

## 14. API REST e eventos SSE

Prefixo `/api`. JSON. Erros no formato **RFC 7807 (Problem Details)**, que o Spring Boot 3 suporta nativamente (`ProblemDetail`).

### 14.1 Autenticação (sessão com cookie)

| Método | Rota | Descrição |
|---|---|---|
| POST | `/api/auth/register` | `{email, displayName, password}` → 201 |
| POST | `/api/auth/login` | cria sessão (cookie `HttpOnly`, `SameSite=Lax`, `Secure` em produção) |
| POST | `/api/auth/logout` | encerra sessão |
| GET  | `/api/me` | usuário logado |

Proteção CSRF ligada (token via cookie `XSRF-TOKEN`, padrão do Spring Security para SPAs).

### 14.2 Kits

| Método | Rota | Descrição |
|---|---|---|
| GET | `/api/kits` | lista kits ativos (id, título, rodadas, durações) |
| GET | `/api/kits/{kitId}/starter.zip` | download só do `starter/` (**sem** testes, para não revelar as rodadas futuras — ADR 0015) |

### 14.3 Partidas

| Método | Rota | Descrição |
|---|---|---|
| POST | `/api/matches` | `{kitId, tier, mode: "SOLO_GHOST"}` → cria a partida, escolhe o fantasma → 201 `{matchId}` |
| POST | `/api/matches/{id}/start` | inicia a rodada 1 |
| GET  | `/api/matches/{id}` | snapshot do estado (para recarregar a página) |
| GET  | `/api/matches/{id}/rounds/{n}/spec` | enunciado da rodada em Markdown (403 se a rodada não começou; 404 se o usuário não participa) |
| GET  | `/api/matches/{id}/rounds/{n}/public-tests` | testes públicos da rodada (`.jsonl`; mesmas regras de acesso) |
| POST | `/api/matches/{id}/rounds/{n}/submissions` | `multipart/form-data` com `file` (zip) → **202** `{submissionId}` |
| GET  | `/api/matches/{id}/rounds/{n}/submissions` | minhas submissões na rodada e seus resultados |
| POST | `/api/matches/{id}/abandon` | desistir |
| GET  | `/api/matches/{id}/result` | resultado final (só em `FINISHED`) |
| GET  | `/api/matches?mine=true` | histórico |
| GET | `/api/duels/{code}` | mostra o convite do duelo (ADR 0028) |
| POST | `/api/duels/{code}/join` | entra no duelo |
| GET | `/api/me/ratings` | meu rating |

No duelo (`mode: "DUEL"`), `start` significa "estou pronto".

**Snapshot de estado (`GET /api/matches/{id}`):**
```json
{
  "id": "…", "state": "ROUND_ACTIVE", "currentRound": 2,
  "serverTime": "2026-11-29T18:00:05Z",
  "round": {"number": 2, "startsAt": "…", "endsAt": "…"},
  "myScore": 100.00,
  "ghost": {"displayName": "Fantasma #12", "events": [ … ]}
}
```

**Relógio no cliente:** o servidor envia `serverTime` e `endsAt`. Ao receber, o cliente guarda `serverTime` e `t0 = performance.now()` e exibe `endsAt - (serverTime + (performance.now() - t0))`. O `performance.now()` é monotônico: não muda se o usuário alterar o relógio do sistema, ao contrário do `Date.now()`. **O servidor não envia "ticks" a cada segundo.**

### 14.4 SSE

`GET /api/matches/{id}/events` (`text/event-stream`), autenticado pela sessão. Implementar com `SseEmitter`. Heartbeat (comentário `: ping`) a cada 15s.

| Evento | Payload | Quando |
|---|---|---|
| `match.state` | snapshot completo (igual ao GET) | ao conectar e a cada mudança de estado |
| `round.started` | `{number, startsAt, endsAt, serverTime}` | início de rodada |
| `round.closed` | `{number}` | prazo atingido |
| `submission.received` | `{submissionId, round, status}` | submissão aceita ou rejeitada |
| `evaluation.completed` | `{submissionId, passed, total, score, cases:[{name, status}]}` | worker terminou |
| `match.finished` | `{finalScore, ghostScore ou opponentScore, result}` | fim |

No duelo, `submission.received`, `evaluation.completed` e o snapshot vão **só** para o dono (ADR 0028).

O cliente **sempre** pode se recuperar com `GET /api/matches/{id}`. O SSE é otimização, não fonte da verdade.

### 14.5 Métricas (Actuator / Micrometer)

- `arena_queue_wait_seconds` (histograma): da criação do job até `RUNNING`.
- `arena_evaluation_duration_seconds` (histograma).
- `arena_evaluations_total{outcome}` (contador: `done`, `failed`).
- `arena_case_results_total{status}` (contador).
- `arena_queue_pending` (gauge).
- `arena_rounds_evaluation_timeout_total` (contador): rodadas fechadas pelo prazo de avaliação sem resultado.

---

## 15. Frontend

Vue 3 + TS + Vite + Pinia + Vue Router. Visual limpo, escuro, sem framework de UI pesado (CSS próprio ou Tailwind, que o Arthur já usa). Em dev, o proxy do Vite encaminha `/api` para `localhost:8080`, mantendo a mesma origem (sessão e SSE funcionam).

### Telas

1. **Login / Cadastro.**
2. **Lobby:** lista de kits → escolher faixa → "Jogar contra fantasma". Botão para baixar o starter.
3. **Partida:**
   - Topo: rodada atual, **cronômetro** (com o offset do servidor), placar Você × Fantasma.
   - Centro: enunciado da rodada (Markdown renderizado com sanitização, ex.: `markdown-it` + `DOMPurify`).
   - Lateral: área de upload do zip (arrastar e soltar), lista das minhas submissões com status em tempo real (`Na fila` → `Avaliando` → `7/8 testes`).
   - Barra do fantasma: progresso revelado conforme o relógio.
4. **Resultado:** pontuação por rodada, tabela de casos (nome + status), feedback explicativo, comparação com o fantasma.
5. **Histórico:** minhas partidas.

### Regras do front

- Nenhuma regra de negócio decide nada no cliente: ele só exibe o que o servidor diz.
- Tratar reconexão do SSE: ao reconectar, buscar o snapshot.
- Estados de carregamento e de erro visíveis em toda ação.

### Feedback explicativo (Etapa 5)

Gerado por **regras + templates** no backend, a partir dos `test_case_results`. Exemplos:

| Situação | Mensagem |
|---|---|
| Caso `TIMEOUT` | "O caso `{nome}` excedeu {X} ms. Verifique laços sem condição de saída." |
| Regressão (passava na rodada anterior, falha agora) | "O caso `{nome}`, da rodada {r}, passava antes e agora falha: sua mudança quebrou um comportamento anterior." |
| `INVALID_OUTPUT` | "Seu programa imprimiu algo que não é JSON no stdout. Use stderr para logs." |
| `CRASHED` com stderr | "Seu programa encerrou com erro. Trecho do log: …" |
| 100% | "Todos os casos ocultos da rodada passaram." |

Cada kit pode ter `hints.yaml` (implementado; ADR 0026) mapeando o nome do caso para uma dica por categoria (ex.: `rejeita_titulo_so_espacos` → "Lembre de considerar strings só com espaços."). As dicas nunca revelam a saída esperada exata.

---

## 16. Etapas de desenvolvimento

Cada etapa tem **entregável**, **critérios de aceite** (todos obrigatórios) e **o que o Arthur aprende**. Estimativas para ~8–12 h/semana são aproximadas.

### Etapa 0 — Validação manual (1–2 semanas, quase sem código)

- Escrever o kit da seção 9 (`spec/`, `starter/`, testes, `reference/`) e um script Python simples que roda os `.jsonl` contra um `main.py` local.
- Rodar 1–2 partidas por chamada com 4–6 devs convidados.
- **Aceite:** anotar comparecimento, quantos concluíram as 3 rodadas, se acharam justo e se jogariam de novo. Registrar em `docs/pilot.md`.
- **Aprende:** a hipótese mais arriscada é testada antes de investir semanas de código.

### Etapa 1 — Núcleo e avaliador local

- Projeto Maven multi-módulo; `arena-core` com: leitura do `kit.yaml`, `KitValidator`, parser do `.jsonl`, harness (comunicação via `Process` local), cálculo de pontuação com `BigDecimal`, máquina de estados da partida.
- `arena-cli`: `arena evaluate --kit kits/api-tarefas --round 3 --submission ./minha-solucao`. Nesta etapa roda `python` **localmente sem sandbox**, usando só as soluções do próprio kit (`reference/` e `starter/`), nunca código de terceiros.
- **Aceite:**
  - `reference/` → 350/350; `starter/` → pontuação esperada documentada.
  - Mesma entrada 5× → saída idêntica (teste automatizado).
  - Testes unitários de pontuação (incluindo desempate) e da máquina de estados.
- **Aprende:** separar domínio de framework, regras reproduzíveis, testes de contrato.

### Etapa 2 — Runner isolado

- Imagem `sandbox/python`, classe `DockerSandboxRunner` em `arena-core` (ou módulo próprio) com todas as flags da seção 11.2.
- Validação do zip (seção 11.3).
- Reinício do container em caso de crash, timeout global.
- Trava de segurança `ARENA_ALLOW_INSECURE_RUNTIME`.
- O CLI passa a usar o sandbox.
- **CI com gVisor:** o gVisor só roda em Linux. No Windows (Docker Desktop), o desenvolvimento usa `ARENA_ALLOW_INSECURE_RUNTIME=true`. A prova real fica num workflow do GitHub Actions (Ubuntu + `runsc` instalado) que roda os testes de ataque em todo push.
- **Aceite:** todos os testes de ataque da seção 11.4 passam automaticamente **no CI com gVisor**. Documento `docs/decisions/000X-sandbox.md` explicando cada flag.
- **Aprende:** Docker a fundo, limites do Linux (cgroups, capabilities, namespaces), gVisor, modelagem de ameaças.

### Etapa 3 — API, persistência e fila

- `arena-api`: Spring Security (sessão), cadastro/login, kits, criação de partida, submissão (`202`), Flyway com o schema da seção 13.
- `arena-worker`: consumo com `SKIP LOCKED`, recuperação de jobs travados, gravação de resultados, `NOTIFY`.
- `docker-compose.yml` com Postgres + API; worker rodando no host (ADR 0017).
- **Aceite:**
  - Teste de integração (Testcontainers): submissão → job → resultado gravado.
  - Teste com 2 workers e 20 jobs: cada job processado **exatamente uma vez**.
  - Matar o worker no meio de um job → o job é retomado depois.
  - Submissão após o prazo → `409` e `status = LATE`.
  - Nova submissão aceita → jobs `PENDING` anteriores da mesma rodada viram `CANCELLED`.
- **Aprende:** processamento assíncrono, transações, concorrência no banco, modelagem relacional.

### Etapa 4 — Partida solo contra fantasma (primeiro marco demonstrável)

- Agendador de prazos, transições idempotentes (`@Version`), SSE, fantasmas seed.
- Frontend completo das telas 1–5 (feedback ainda simples: só status dos casos).
- **Aceite:**
  - Partida de ponta a ponta sem intervenção manual.
  - Recarregar a página no meio da partida restaura o estado correto.
  - O cronômetro não depende do relógio do cliente (teste alterando o relógio da máquina **durante** a rodada).
  - Avaliação que não termina até `ends_at + 120 s` → rodada fecha e a partida segue.
  - Vídeo curto ou GIF da partida no README.
- **Ponto de parada válido:** se o projeto parar aqui, já é um case completo de portfólio.
- **Aprende:** tempo real com SSE, máquinas de estado em produção, sincronização de relógio, integração front-back.

### Etapa 5 — Feedback explicativo e observabilidade

- Motor de feedback por regras (seção 15) + `hints.yaml`.
- Métricas da seção 14.5; dashboard simples (Grafana via compose, opcional) ou um print das métricas no README.
- **Aceite:** cada categoria de falha gera a mensagem correta (testes unitários); métricas visíveis em `/actuator/prometheus`.
- **Aprende:** design de feedback útil, observabilidade.

### Etapa 6 — Duelo privado 1v1

- Modo `DUEL`: criar sala → link de convite → os dois entram → início sincronizado.
- Regras de abandono (seção 12.2), resultado com vencedor e desempate.
- Rating **Glicko-2** por `(linguagem, faixa)`, só para duelos.
- **Aceite:** testes do Glicko-2 contra os valores do exemplo do artigo original de Mark Glickman; duas sessões de navegador jogando a mesma partida.
- **Aprende:** sincronização entre usuários, sistemas de rating.

### Etapa 7 — Endurecimento e beta fechado

- Rate limits, revisão de autorização em todas as rotas (um usuário nunca acessa a partida ou as submissões de outro), headers de segurança, logs de auditoria.
- Revisão de segurança do runner (checklist da seção 11 inteira).
- Deploy num VPS com gVisor instalado e HTTPS.
- Beta com convidados.
- **Aceite:** checklist de segurança assinado no `docs/security-review.md`; beta realizado e aprendizados registrados.

### Depois do MVP (somente se as etapas anteriores provarem valor)

IA explicando resultados (consultiva, sem peso no placar), kit em Java, mais kits, matchmaking, ranking público, editor no navegador.

---

## 17. Registro de decisões

Cada decisão importante vira um arquivo em `docs/decisions/NNNN-titulo.md` com: **Contexto**, **Decisão**, **Alternativas consideradas**, **Consequências**.

### Decisões já tomadas

| # | Decisão | Motivo curto |
|---|---|---|
| 0001 | Backend Java 21 + Spring Boot 3 | Experiência do Arthur, mercado |
| 0002 | Desafios em Python 3.12 | Sandbox leve e rápido |
| 0003 | SSE + REST, sem WebSocket | Fluxo unidirecional, mais simples |
| 0004 | Sessão com cookie, sem JWT | `EventSource` não envia headers |
| 0005 | PostgreSQL como fila (`SKIP LOCKED`) | Menos infraestrutura, padrão real |
| 0006 | Programa do jogador via stdin/stdout JSON Lines | Evita rodar servidor web no sandbox |
| 0007 | Harness fora do sandbox | Protege os testes ocultos |
| 0008 | Docker + gVisor; não escrever isolamento do zero | Segurança madura |
| 0009 | IA nunca decide o placar | Determinismo e justiça |
| 0010 | Submissão por upload de zip | Jogador usa o próprio editor |
| 0011 | Pontuação com `BigDecimal` | Determinismo entre máquinas |
| 0012 | Avaliação cumulativa (rodada N testa 1..N) | Mede regressão |
| 0013 | Uso de IA pelo jogador permitido ("livro aberto") | Impossível fiscalizar remotamente |
| 0014 | MVP é solo contra fantasma | Não depende de dois jogadores online |

### Decisões tomadas na v1.1 (aceitas em 29/11/2026)

| # | Decisão | Motivo curto |
|---|---|---|
| 0015 | Enunciado e testes públicos liberados por rodada, via `/api/matches/{id}` | O `starter.zip` vazava as rodadas futuras |
| 0016 | `python -u` + `PYTHONHASHSEED=0` + folga de 10% no timeout | Remove fontes ocultas de não determinismo |
| 0017 | Worker roda no host, fora do Compose | Socket Docker no container = root; bind mount resolve no host |
| 0018 | Grupo `arena-sandbox` (gid 10001), normalização do zip, pipes limitados, labels | Sandbox precisa ler os arquivos; robustez do runner |
| 0019 | Contrato fechado do kit e semântica do harness | Precedência de erros, tipos, comparação e timeout sem ambiguidade |
| 0020 | Prazo de avaliação da rodada, `CANCELLED`, cronômetro monotônico, fantasma por faixa | Partida nunca trava; cronômetro resiste à troca de relógio |
| 0021 | Núcleo Java: Jackson + picocli, pontuação com divisão única, paridade com o Python | Determinismo verificável entre implementações |
| 0022 | Runner Docker + gVisor (flag por flag), módulo `arena-sandbox`, pasta-base 0700 | Isolamento testado contra cada ataque da 11.4 |
| 0023 | stderr dos ocultos não vai ao jogador; só nos testes públicos | Evita reconstruir os testes ocultos pelo log |
| 0024 | API/worker/fila: módulo `arena-schema`, JPA + SQL explícito na fila, fencing, códigos HTTP da submissão | "Exatamente uma vez" e auditoria de LATE/REJECTED |
| 0025 | Agendador idempotente, placar congelado no fechamento, fantasmas sintéticos/reais, SSE após commit, cronômetro monotônico | Partida jogável e placar imutável |
| 0026 | Feedback por regras com entrada restrita (nome+status), `hints.yaml`, métricas da 14.5 e painel Grafana opcional | Explicar a falha sem revelar os testes |
| 0027 | Código aberto (Apache-2.0); kits de treino públicos e kits competitivos em repositório privado | Os testes do `api-tarefas` já são públicos |
| 0028 | Duelo por convite, snapshot e SSE por jogador, W.O., Glicko-2 só em kit competitivo | Nenhum jogador vê a rodada do outro; rating aplicado uma vez |
| 0029 | Endurecimento, nome Shipfight, `--ipc=none`, `--log-driver=none` e `--pull=never` no sandbox | Revisão de segurança da Etapa 7 |
| 0030 | Desafios diários gerados por bot, testes por mutação, cinco linguagens | Variedade sem revisão manual e sem afrouxar o sandbox |

### Decisões em aberto

- Quanto do código do adversário mostrar no resultado de um duelo (padrão atual: nenhum).
- Se a rodada 3 deve, no futuro, avaliar os **testes escritos pelo jogador** (rodando-os contra implementações com bugs conhecidos).
- Armazenar zips no banco (atual) ou em armazenamento de objetos (S3/MinIO) quando crescer.
- Onde hospedar o beta (VPS com suporte a gVisor).

---

## 18. Fora do escopo (não implementar)

- Editor de código no navegador.
- Partidas com mais de 2 participantes.
- Matchmaking automático e ranking global público.
- Prêmios, apostas, monetização.
- ~~Mais de uma linguagem de desafio.~~ Revogado pela ADR 0030 (Python, JavaScript, TypeScript, Java e PHP).
- IA avaliando ou decidindo o vencedor.
- Instalação de dependências pelo jogador (`requirements.txt`, Dockerfile próprio).
- Aplicativo móvel, chat, perfis sociais, temporadas, ligas, torneios.
- Login social (OAuth): opcional só depois da Etapa 7.
- Kubernetes, microsserviços além de API + worker, Kafka/RabbitMQ.

---

## 19. Riscos conhecidos

| Risco | Mitigação |
|---|---|
| Escape do sandbox | gVisor + flags + testes de ataque; não abrir ao público antes da Etapa 7 |
| Tarefas difíceis de avaliar objetivamente | Contrato fixo de entrada/saída por operação; validação `reference`/`starter` |
| Escopo crescer e o projeto não terminar | Seguir as etapas; a Etapa 4 é um ponto de parada válido; respeitar a seção 18 |
| Competir com outros projetos do Arthur | Decidir explicitamente qual projeto pausa antes de começar (recomendação: fechar o README e os testes do MoneyX primeiro) |
| Testes ocultos vazarem | Nunca entram no container; o feedback mostra só nomes e tipos de falha |
| Fila lenta atrasando rodadas | Métrica `arena_queue_wait_seconds`; concorrência do worker configurável |
| Resultado não reproduzível | `BigDecimal`, imagem por digest, hash dos testes, `PYTHONHASHSEED=0`, folga de timeout, teste de 5 execuções |
| Worker com acesso ao Docker (equivale a root) | Worker em máquina dedicada; avaliar Docker rootless/Podman na Etapa 7 (ADR 0017) |
| Testes de ataque não rodam no Windows (sem gVisor) | CI Linux com gVisor como fonte da verdade (Etapa 2) |

---

*Fim da especificação. Dúvidas ou mudanças: registre na seção 17 antes de implementar.*
