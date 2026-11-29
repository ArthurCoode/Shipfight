# Piloto — Etapa 0

> **Objetivo:** testar a hipótese mais arriscada antes de escrever o Java. Devs acham justo e divertido um duelo de 3 rodadas de 15–20 min avaliado por testes ocultos?
> **Formato:** 1–2 partidas por chamada de vídeo, com 4–6 devs convidados.

## Preparação (organizador)

1. Validar o kit: `python tools/arena_local.py validate --kit kits/api-tarefas` (deve terminar com "Kit válido.").
2. Montar o pacote inicial do jogador:
   - a pasta `kits/api-tarefas/starter/` (`main.py`, `tasks.py`, `README.md`);
   - o arquivo `tools/arena_local.py`.
3. **Não** enviar nada de `spec/` nem de `tests/` antes da hora. `tests/hidden/` e `reference/` **nunca** saem da sua máquina.
4. Abrir o Docker Desktop: as submissões dos convidados são **código de terceiros** e rodam com `--docker`.

## Roteiro da sessão

| Tempo | O quê |
|---|---|
| 0:00 | Boas-vindas, explicar as regras (placar = testes ocultos, tempo só desempata, livro aberto). Enviar o pacote inicial. 5 min para lerem o README. |
| 0:05 | **Rodada 1** (15 min): enviar `spec/round-1.md` + `tests/public/round-1.jsonl`. |
| 0:20 | Receber os zips. Avaliar e anunciar só **nome do caso + status**. |
| 0:25 | **Rodada 2** (15 min): `round-2.md` + `round-2.jsonl`. |
| 0:45 | Avaliar. |
| 0:50 | **Rodada 3** (20 min): `round-3.md` + `round-3.jsonl`. |
| 1:10 | Avaliar, placar final, conversa de feedback (perguntas abaixo). |

Avaliar uma submissão (cumulativo, rodada N roda os ocultos de 1..N):

```bash
python tools/arena_local.py evaluate --kit kits/api-tarefas --round 2 --docker --program caminho/para/submissao.zip
```

Placar final de um jogador (a última submissão de cada rodada):

```bash
python tools/arena_local.py score --kit kits/api-tarefas --docker \
  --round1 r1.zip --round2 r2.zip --round3 r3.zip
```

Ao mostrar o resultado, **não** use `--show-stderr` na tela compartilhada: o stderr pode conter o que o programa recebeu dos testes ocultos (ver "Decisões em aberto" na spec).

## Perguntas de feedback (ao final)

1. De 1 a 5, quão **justo** pareceu o placar? Por quê?
2. Algum enunciado ficou ambíguo? Qual?
3. O tempo das rodadas foi curto, bom ou longo?
4. O feedback (nome do caso + status) foi suficiente para entender o que errou?
5. Você jogaria de novo? Contra um amigo? Contra um "fantasma"?
6. O que tornaria isso mais divertido?

## Registro

### Sessão 1 — dd/mm/aaaa

| Convidado | Faixa | Compareceu | Concluiu as 3 rodadas | R1 | R2 | R3 | Final | Justo (1–5) | Jogaria de novo |
|---|---|---|---|---|---|---|---|---|---|
| | | | | | | | | | |

**Ambiguidades apontadas:**

**Problemas técnicos:**

**Citações marcantes:**

### Conclusões

- Comparecimento: _ de _ convidados.
- Concluíram as 3 rodadas: _ de _.
- Média de justiça: _.
- Jogariam de novo: _ de _.
- **Decisão:** seguir para a Etapa 1? Ajustar o kit (nova versão) antes?
