# Arena

Plataforma de duelos curtos de programação. O jogador evolui um projeto em 3 rodadas cronometradas e cada submissão é avaliada por **testes ocultos** dentro de um sandbox isolado. O placar é **determinístico**: a mesma submissão sempre gera a mesma pontuação, e nenhuma IA decide o vencedor.

Especificação completa: [`ESPEC-ARENA.md`](ESPEC-ARENA.md). Decisões técnicas: [`docs/decisions/`](docs/decisions/).

## Status

| Etapa | Situação |
|---|---|
| **0 — Validação manual** | Kit e avaliador local prontos; **piloto com devs pendente** ([`docs/pilot.md`](docs/pilot.md)) |
| 1 — Núcleo Java e CLI | Não iniciada |
| 2 — Runner isolado (gVisor) | Não iniciada |
| 3 — API, persistência e fila | Não iniciada |
| 4 — Partida solo contra fantasma | Não iniciada |

## Estrutura

```
arena/
├── ESPEC-ARENA.md
├── docs/
│   ├── decisions/          # ADRs
│   └── pilot.md            # roteiro e registro do piloto
├── kits/
│   └── api-tarefas/        # kit inicial
│       ├── kit.yaml        # metadados, limites e pesos das rodadas
│       ├── spec/           # enunciados das rodadas
│       ├── starter/        # o que o jogador recebe
│       ├── tests/public/   # testes que o jogador vê (não pontuam)
│       ├── tests/hidden/   # testes que pontuam (NUNCA saem do servidor)
│       └── reference/      # solução de referência (valida o kit)
└── tools/
    └── arena_local.py      # avaliador local (protótipo do harness)
```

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
