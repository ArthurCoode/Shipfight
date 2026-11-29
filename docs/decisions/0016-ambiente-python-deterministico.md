# 0016 — Ambiente Python determinístico e escopo da garantia de determinismo

- **Status:** aceita (29/11/2026)
- **Data:** 29/11/2026
- **Afeta:** ESPEC seções 1, 7.1, 7.2, 10.4, 11.1

## Contexto

A regra de ouro diz que a mesma submissão, com o mesmo kit e a mesma imagem, sempre gera o mesmo placar. Três detalhes do Python e do runner quebravam isso sem ninguém perceber:

1. **Buffering do stdout.** Quando o stdout é um pipe, o Python acumula a saída em blocos. Um `print()` sem `flush=True` não chega ao harness e o caso termina em `TIMEOUT`, mesmo com o código correto.
2. **Hash aleatório.** O `hash()` de strings muda a cada processo (`PYTHONHASHSEED` aleatório). Se o jogador monta uma lista iterando um `set` de strings, a ordem muda entre execuções. Como "ordem de listas importa", o resultado oscila.
3. **Timeout por relógio de parede.** Uma solução correta que leva 1,8 s com limite de 2 s passa ou falha conforme a carga da máquina.

Há também um problema menor: com `/app` somente leitura, o Python tenta gravar o `__pycache__`, falha em silêncio e perde tempo.

## Decisão

1. A imagem do sandbox define:
   ```dockerfile
   ENV PYTHONUNBUFFERED=1 \
       PYTHONDONTWRITEBYTECODE=1 \
       PYTHONHASHSEED=0 \
       PYTHONUTF8=1
   ```
   (`PYTHONUTF8` força UTF-8 no stdin/stdout. No Linux já é o padrão, mas no Windows um pipe usaria cp1252 e um `"ã"` viraria `INVALID_OUTPUT`.)
   e o `entrypoint` do kit passa a ser `["python", "-u", "main.py"]`. O CLI da Etapa 1 (sem sandbox) injeta as mesmas variáveis no `ProcessBuilder`.
2. **O escopo da garantia fica documentado.** O determinismo vale para programas que (a) não dependem de relógio, aleatoriedade ou identidade de objetos, e (b) ficam bem abaixo dos limites de tempo e memória. Fora disso, a plataforma não promete nada.
3. **Folga obrigatória no kit.** O `KitValidator` exige que a solução de `reference/` execute cada caso em no máximo **10% de `case_timeout_ms`**. Isso garante que o limite mede laço infinito, não micro-desempenho.
4. **O teste de reprodutibilidade** (5 execuções) compara `passed`, `total`, `score` e o status de cada caso. Campos de duração (`duration_ms`) ficam **fora** da comparação.

## Alternativas consideradas

- **Medir tempo de CPU em vez de tempo de parede.** É mais justo sob carga, mas mais difícil de medir de forma confiável através do gVisor. Pode ser reavaliado depois do MVP.
- **Ensinar o jogador a usar `flush=True`.** Isso só transfere um detalhe de infraestrutura para o jogador, e alguém sempre vai esquecer.

## Consequências

- Some uma classe inteira de "meu código está certo, mas deu TIMEOUT".
- O README do kit ainda deve recomendar `print(..., flush=True)` como boa prática, mas a correção não depende disso.
