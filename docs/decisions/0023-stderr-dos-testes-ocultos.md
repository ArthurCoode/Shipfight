# 0023 — stderr das avaliações ocultas não é mostrado ao jogador

- **Status:** aceita (29/11/2026)
- **Data:** 29/11/2026
- **Afeta:** ESPEC seções 8.1, 11.5, 14, 15. Fecha a decisão em aberto da seção 17.

## Contexto

A seção 8.1 dizia que o stderr do programa é "capturado (limitado a 64 KB) e mostrado ao jogador como log". Mas o programa recebe pelo stdin as **entradas** de cada caso oculto. Um jogador pode gravar no stderr tudo o que recebe e, ao longo de 10 submissões por rodada, reconstruir os testes ocultos: entradas e, por tentativa e erro, as saídas esperadas. Isso anula a seção 11.5 ("o feedback nunca inclui o conteúdo esperado dos testes ocultos").

## Decisão

| Execução | O que o jogador vê | O que fica guardado |
|---|---|---|
| **Testes públicos** ("teste rápido", MVP+) | stderr completo (até 64 KB) | — |
| **Avaliação oculta** | nome do caso + status. Em CRASHED, só a mensagem fixa "seu programa encerrou com erro" | `evaluation_results.stderr_excerpt`, só para o organizador |

A API **nunca** devolve `stderr_excerpt` nem o `detail` (enviado/esperado/recebido) de um caso oculto. No CLI, o stderr dos ocultos só aparece com `--show-stderr`, para uso do organizador.

## Alternativas consideradas

- **Mostrar só a última linha do traceback.** O próprio jogador controla a mensagem da exceção (`raise Exception(str(comando))`), então vaza do mesmo jeito.
- **Filtrar o stderr procurando dados dos testes.** Frágil: o jogador codifica os dados (base64, hash, um caractere por submissão).
- **Mostrar tudo.** Simples, mas transforma 10 submissões num oráculo dos testes ocultos.

## Consequências

- O jogador perde o traceback de um crash nos ocultos. Para depurar, ele roda os **testes públicos** localmente (`arena_local.py run`), que mostram tudo.
- O feedback por regras da Etapa 5 fica limitado a nome do caso, status e dicas do `hints.yaml`, que já era o plano da seção 15.
- A mensagem "CRASHED com stderr" da tabela de feedback da seção 15 vale só para os testes públicos.
