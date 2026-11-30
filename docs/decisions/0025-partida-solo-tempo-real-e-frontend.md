# 0025 — Partida solo: agendador, placar congelado, fantasmas, SSE e frontend (Etapa 4)

- **Status:** aceita (29/11/2026)
- **Data:** 29/11/2026
- **Afeta:** ESPEC seções 10, 12, 14.3, 14.4, 15, 16 (Etapa 4)

## Contexto

A Etapa 4 transforma as peças da Etapa 3 numa partida jogável: as rodadas precisam avançar sozinhas pelo relógio do servidor, o placar precisa sair com desempate contra o fantasma, e o navegador precisa ver tudo em tempo real sem que isso vire fonte de inconsistência.

## Decisão

### Agendador (`RoundScheduler` + `MatchTransitions`)
- A cada 1 s, `ROUND_ACTIVE` com `ends_at` vencido vira `ROUND_EVALUATING`. `ROUND_EVALUATING` avança quando, **e só quando**, se passaram pelo menos `ends_at + 10 s` (intervalo da seção 12.1) **e** a avaliação terminou, ou se chegou a `ends_at + 120 s` (ADR 0020).
- Cada transição é uma transação própria que **reconfere o estado** antes de agir, e o `@Version` da partida protege contra corrida. Há teste com 8 execuções simultâneas do agendador: a partida avança uma vez só.
- **Submissão em trânsito:** uma submissão recebida **antes** do prazo é aceita mesmo que a rodada já esteja em `ROUND_EVALUATING`. O intervalo de 10 s garante que ela entra antes da rodada seguinte.

### Placar congela no fechamento da rodada
Um resultado só conta se a avaliação terminou até o **fechamento** da rodada: o início da seguinte, ou o fim da partida. Os dois instantes já estão no banco. Se a avaliação estourou os 120 s, a rodada vale 0 (RUNNER_ABORTED) **para sempre**, mesmo que o worker termine depois. Sem isso, o placar de uma partida terminada mudaria com o tempo, o que quebraria a seção 10.4.

### Pontuação e desempate
`MatchScoring` só escolhe a **última submissão válida** de cada rodada. A conta é do arena-core (`ScoreCalculator`, `TieBreaker`), a mesma testada nas Etapas 1 e 2.

### Fantasmas
- **Sintéticos (seed):** um por faixa, gerado a partir da `reference/` (passa em tudo) com tempos simulados: 90% da duração de cada rodada na faixa júnior, 75% na plena e 60% na sênior. São marcados `is_synthetic`. Limitação: o sintético sempre faz a pontuação máxima, então contra ele só se ganha no desempate pelo tempo.
- **Reais:** toda partida FINISHED com pontuação acima de zero vira um fantasma. A linha do tempo contém as avaliações que contaram para o placar, e o nome é neutro ("Fantasma #N"), sem expor quem jogou.
- **Escolha:** mesma versão do kit e mesma faixa, **reais primeiro** e aleatório entre eles.
- **Visual:** o servidor manda a linha do tempo inteira no snapshot, e o cliente revela os eventos pelo relógio do servidor. O `finalScore` do fantasma só vai no snapshot depois do fim da partida.

### Tempo real (SSE)
- `GET /api/matches/{id}/events` com `SseEmitter`, heartbeat `: ping` a cada 15 s e `match.state` (snapshot completo) ao conectar.
- Os eventos de transição são publicados dentro da transação e **entregues só depois do commit** (`@TransactionalEventListener(AFTER_COMMIT)`). O navegador nunca vê um estado desfeito por rollback.
- `evaluation.completed` vem do `NOTIFY` que o worker emite. A API faz `LISTEN` numa conexão dedicada e reconecta se ela cair.
- O SSE é **otimização, não fonte da verdade**: em toda (re)conexão o cliente busca o snapshot.
- Barramento em memória: com várias instâncias da API, cada uma só avisa as conexões dela. O snapshot cobre a diferença. Um barramento distribuído fica para depois do MVP.
- `dispatcherTypeMatchers(ASYNC).permitAll()`: as escritas assíncronas do SSE passam de novo pelo filtro de segurança, e a requisição original já foi autorizada.

### Frontend (Vue 3 + TypeScript + Vite + Pinia)
- **Cronômetro:** `agora no servidor = serverTime + (performance.now() − t0)`. `performance.now()` é monotônico, então mudar o relógio do sistema não afeta nada. Há teste que adianta o relógio em 1h30 e atrasa em anos.
- **Regras no servidor:** o cliente não decide nada. A pontuação máxima vem no snapshot (`maxScore`), sem número fixo no front.
- **Enunciado:** Markdown com `html: false` + DOMPurify (duas barreiras).
- Sem framework de UI: CSS próprio, tema escuro.
- **Versões:** fiquei nas linhas que conheço (Vue Router 4, Pinia 3, TypeScript 5.9), todas publicadas há pelo menos duas semanas. As majors mais novas (Vue Router 5, Pinia 4, TypeScript 7) ficam para uma atualização própria.

### Demonstração
`ARENA_ROUND_DURATION_OVERRIDE` (ex.: `60s`) encurta todas as rodadas, para gravar o GIF sem esperar 50 minutos. Fica vazio por padrão e é **só para demonstração**.

## Alternativas consideradas

- **WebSocket:** a ADR 0003 já descartou: o fluxo é servidor → cliente.
- **Recalcular o placar sempre com o que estiver no banco:** um resultado atrasado mudaria partidas terminadas.
- **Fantasmas sintéticos com pontuações inventadas:** dariam adversários mais variados, mas apresentariam dados que nenhuma solução real produziu. A alternativa honesta é gravar fantasmas reais jogando (seção 12.3), e o sistema já faz isso automaticamente.
- **Agendamento por partida (timers em memória):** perde os prazos se a API reiniciar. A consulta a cada segundo sobrevive a reinícios.

## Consequências

- A partida é jogável de ponta a ponta, e isso foi verificado com Compose + worker + Vite: 3 rodadas, 350/350, WIN contra um fantasma real.
- O placar de uma partida terminada é imutável e reproduzível.
- Fantasmas reais começam a existir assim que as pessoas jogam. Antes disso, o sintético de referência é um adversário muito forte.
