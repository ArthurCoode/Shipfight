# 0019 — Contrato fechado do kit "API de Tarefas" e semântica do harness

- **Status:** aceita (29/11/2026)
- **Data:** 29/11/2026
- **Afeta:** ESPEC seções 7.2, 8, 9

## Contexto

A v1.0 deixava em aberto pontos que um jogador contestaria com razão:

- precedência entre erros (título vazio **e** status inválido);
- se toda operação rejeitada preserva o próximo id, ou só a da rodada 1;
- quais tipos os testes podem enviar (`title: null`? `id: "1"`?);
- o que conta como "espaço" e como "caractere";
- como a comparação trata objetos aninhados, listas e números;
- se o timeout vale por step ou pelo caso inteiro;
- `reset` enviado pelo harness **e** escrito no caso de teste.

Havia ainda um risco de contradição na avaliação cumulativa: a rodada 3 muda o comportamento da rodada 1 (trim do título). Um teste da rodada 1 que conferisse `" abc "` gravado sem trim tornaria a rodada 3 impossível de gabaritar.

## Decisão

### Contrato do kit
1. **Tipos enviados pelos testes:** `title` é string, ou fica ausente, ou é `null` (tratado como ausente). `status` é sempre string quando presente. `id` é sempre inteiro. Os testes ocultos **não** enviam outros tipos.
2. **Ordem de validação (única):**
   - `create_task`: título (`TITLE_REQUIRED`, depois `TITLE_TOO_LONG`) e então status (`INVALID_STATUS`).
   - `update_status`: existência (`TASK_NOT_FOUND`) e então status (`INVALID_STATUS`).
   - `list_tasks`: status (`INVALID_STATUS`).
3. **Atomicidade:** toda operação que retorna erro **não altera estado e não consome id**, em qualquer rodada.
4. **Espaços e tamanho:** "só espaços" significa `title.strip() == ""` (o `str.strip()` do Python sem argumentos, que remove espaços Unicode, `\t` e `\n`). O tamanho é `len(title.strip())`, em code points.
5. **Status válidos:** exatamente `"todo"`, `"doing"`, `"done"`, diferenciando maiúsculas de minúsculas.
6. **Não contradição entre rodadas:** testes da rodada *k* não podem afirmar comportamento que uma rodada posterior muda. Exemplo: rodadas 1 e 2 não conferem o título gravado quando ele tem espaços nas pontas. O `KitValidator` pega violações porque exige `reference/` com 100% em todos os ocultos.
7. **Discriminação do starter:** **cada** caso oculto novo da rodada *N* precisa falhar no starter. Comportamentos "positivos" (criar, listar) são conferidos como steps intermediários dentro desses casos, não como casos isolados.
8. **Nomes de caso** são únicos no kit inteiro (exigência da PK de `test_case_results`). O `KitValidator` checa isso.

### Semântica do harness
1. **Reset automático:** o harness envia `reset` antes de cada caso. Os arquivos `.jsonl` **não** contêm `reset`.
2. **Comparação (`expect` × resposta):**
   - Objeto: toda chave de `expect` precisa existir na resposta e casar recursivamente. Chaves extras são ignoradas.
   - Lista: mesmo tamanho, mesma ordem, cada elemento casando recursivamente.
   - Número: comparação por valor numérico (`1` casa com `1.0`).
   - String, booleano e `null`: igualdade exata.
3. **Timeout por caso:** `case_timeout_ms` é o tempo total do caso, do `reset` até a última resposta, controlado por um único deadline.
4. **Resposta com `id` diferente do esperado**, ou linha vazia no stdout, vira `INVALID_OUTPUT`.

## Alternativas consideradas

- **Criar um erro genérico `INVALID_ARGUMENT` para tipos errados.** É mais completo, mas aumenta a carga da rodada 1 de 15 minutos sem medir nada de interessante.
- **Permitir casos "positivos" marcados como `regression_guard`.** Dá mais flexibilidade, mas acrescenta um campo e uma regra no validador. Pode entrar quando houver um segundo kit.

## Consequências

- O enunciado de cada rodada e o `README` do starter passam a citar esse contrato.
- Fica mais fácil escrever os testes ocultos: o espaço de entradas é fechado.
