# 0021 — Núcleo Java: bibliotecas, pontuação exata e paridade com o avaliador Python

- **Status:** aceita (29/11/2026)
- **Data:** 29/11/2026
- **Afeta:** ESPEC seções 6.3, 10.1, 16 (Etapa 1)

## Contexto

A Etapa 1 reimplementa em Java (`arena-core` + `arena-cli`) o avaliador que a Etapa 0 prototipou em Python (`tools/arena_local.py`). Quatro decisões precisavam ser tomadas:

1. quais bibliotecas usar para JSON, YAML e linha de comando;
2. como cumprir "arredondar só no final" se as parcelas são dízimas (ex.: 150 × 7/26);
3. como garantir que Java e Python pontuam igual;
4. como o CLI respeita a regra 7 ("nenhum código de jogador fora do sandbox") antes de o sandbox existir.

## Decisão

### Bibliotecas
- **Jackson** (`databind` + `dataformat-yaml`): uma única família para JSON Lines e `kit.yaml`. Foi configurado para ser tão estrito quanto o `json.loads` do Python:
  - `FAIL_ON_TRAILING_TOKENS`: rejeita `{"ok":true} lixo`;
  - `USE_BIG_DECIMAL_FOR_FLOATS` no YAML: pesos exatos, sem `double`;
  - decodificação UTF-8 estrita no stdout: byte inválido vira `INVALID_OUTPUT`, não `?`.
- **picocli** no CLI: subcomandos, `--help` e validação de opções sem escrever parser à mão.
- O mapeamento do `kit.yaml` é **manual** (árvore → records), sem anotações: as mensagens de erro saem em português e o modelo fica livre de dependências de biblioteca.

### Pontuação exata com uma única divisão
`Σ n_r / t_r` é levado a denominador comum (`Π t_r`), os numeradores são somados com `BigDecimal` exato e acontece **uma** divisão com `HALF_UP` e 2 casas. É matematicamente igual ao `Fraction` do Python. `RoundScore` guarda passed/total/peso, não pontos já divididos, e `displayPoints()` existe só para exibição.

### Paridade com o Python (testes de contrato)
Testes automatizados conferem que o Java produz exatamente os números do protótipo:
- `hidden_tests_hash` = `b9a7094f…`;
- reference = 350,00; starter = 0,00;
- "só a rodada 1 resolvida" = 190,38.

Se um deles quebrar, as implementações divergiram.

### `--trusted` obrigatório no CLI
`evaluate` e `score` recusam rodar sem `--trusted`, que é a confirmação de que o código é do usuário ou do kit. `validate` não exige: só roda `reference/` e `starter/`. Para código de terceiros até a Etapa 2: `tools/arena_local.py --docker`.

### Costura para a Etapa 2
O harness depende só da interface `ProgramLauncher`. Na Etapa 2, um launcher Docker+gVisor entra no lugar do `LocalProcessLauncher` sem mudar o harness. O `PlayerProcess` já aceita um `killHook` (o `docker kill`).

## Alternativas consideradas

- **SnakeYAML + Jackson:** duas bibliotecas para o mesmo problema.
- **Arredondar cada rodada e somar:** viola a seção 10.1. Três parcelas de 1/3 dariam 99,99 em vez de 100,00 (há teste para isso).
- **`MathContext.DECIMAL128` nas divisões intermediárias:** quase sempre correto, mas pode errar a fronteira de meio centavo. A divisão única é exata e não custa mais.
- **Parser de argumentos manual:** menos uma dependência, mas pior de manter e de usar.

## Consequências

- `arena-core` depende só do Jackson. O CLI é um jar único (`maven-shade`).
- O avaliador Python segue como referência executável do contrato, e o CI roda os dois.
