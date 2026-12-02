# 0030 — Desafios diários, bot gerador e várias linguagens

- **Status:** aceita (01/12/2026)
- **Data:** 01/12/2026
- **Afeta:** ESPEC seções 5, 7, 8, 11, 13, 14, 15 e 18

## Contexto

Havia um único desafio, em Python, igual nas três faixas. O dono do projeto pediu 5 desafios por dia em cada faixa, nas linguagens mais usadas, atualizados por um bot. Isso **revoga o item "mais de uma linguagem de desafio" da seção 18**.

O risco não é gerar desafios: é publicar, todo dia e sem revisão humana, um desafio ambíguo, impossível ou com teste errado.

## Decisão

### Linguagens
Python, JavaScript, TypeScript, Java e PHP. O comando, a imagem e as variáveis são fixos no código (`Language`); o kit só declara quais aceita. As flags do sandbox são as mesmas para todas. O Java tem folga maior só para **subir** (15 s), porque compila do fonte; o prazo dos casos é igual.

**Go e C# ficaram de fora:** precisam compilar, e o `/tmp` do sandbox é pequeno e não executa. Exigem uma etapa de compilação isolada, com seu próprio modelo de ameaças. Afrouxar o sandbox não é alternativa.

### Um kit, várias linguagens
`languages` no `kit.yaml`, com `starter/<linguagem>/` e `reference/<linguagem>/`. Enunciado e testes são os mesmos. A partida grava a linguagem (`matches.language`), que define starter, zip aceito, sandbox e grupo de rating. Kits antigos continuam válidos.

### Modelos, e não textos prontos
Um desafio é um **modelo** numa linguagem mínima (S-expressions): operações e regras com nome, rodada e o texto que o jogador lê, ao lado do código que as cobra. São 18 modelos (6 por faixa), cada um com 3 temas e parâmetros sorteáveis. Por dia entram 5 por faixa, em rodízio.

### Testes por mutação
Para cada regra, o gerador procura uma sequência de comandos cuja resposta **muda se aquela regra for removida**, e o mesmo para comparações de limite trocadas (`<` por `<=`). Regra sem caso que a cubra reprova o desafio. Todo caso da rodada N passa na solução com só as rodadas 1..N **e** na completa.

### A prova
Antes de publicar, a referência de cada linguagem passa em todos os casos no sandbox real, e o starter falha em todos sem quebrar. As referências são interpretadores escritos separadamente em cada linguagem: um erro do motor que calcula as respostas aparece como divergência. O dia é publicado inteiro, por rename atômico.

### O bot
Roda dentro do worker, que já controla o sandbox. A cada 10 minutos garante hoje e amanhã. Se falhar, a API mantém em cartaz o último dia disponível e a tela avisa. Métricas: `arena_daily_published_total` e `arena_daily_failures_total`.

O sorteio vem de `HMAC(ARENA_DAILY_SECRET, dia)`. Os modelos são públicos, mas sem o segredo ninguém calcula os testes do dia. Por isso, e porque os modelos são públicos, **desafios diários nunca valem rating** (ADR 0027).

## Alternativas consideradas

- **IA gerando desafios:** custo por dia, não determinística, e os testes precisariam de revisão humana.
- **Escrever centenas de desafios à mão em 5 linguagens:** inviável de manter e de provar.
- **Um kit por linguagem:** 75 por dia, com os mesmos testes copiados.
- **Cron separado:** outro processo com acesso ao Docker.

## Consequências

- A variedade é finita: os temas e números mudam, mas o **tipo** de problema volta. Novos modelos entram só com texto, sem mexer no código.
- Cada dia ocupa cerca de 3 MB e não é apagado, porque o resultado das partidas lê o kit do disco.
- Perder o segredo não quebra nada publicado; vazá-lo expõe os dias futuros.
- **Um dia já registrado pela API não se refaz.** O hash dos testes fica no banco, e a API recusa outro conteúdo com o mesmo id e versão (ADR 0024). Para trocar um dia sem partidas: apagar o registro dele e reiniciar a API. Com partidas, nunca: elas dependem daqueles testes.
- A prova foi testada por sabotagem: referência com limite trocado, ordenação invertida, sem desfazer erro, starter que não compila e oráculo com conta errada. As cinco foram recusadas. As duas primeiras versões do gerador deixavam passar ordem e atomicidade; os mutantes de ordem, operador e "sem desfazer" vieram daí.
- O enunciado é montado a partir das regras: é completo, mas a clareza para humanos precisa ser validada no piloto.
