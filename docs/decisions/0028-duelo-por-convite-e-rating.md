# 0028 — Duelo por convite e rating Glicko-2 (Etapa 6)

- **Status:** aceita (01/12/2026)
- **Data:** 01/12/2026
- **Afeta:** ESPEC seções 11.5, 12, 13, 14, 15, 16 (Etapa 6)

## Contexto

Até a Etapa 5 a partida tinha um jogador só, e várias partes assumiam isso: o snapshot pegava "o" jogador da partida e o SSE transmitia tudo a todas as conexões. Num duelo, o adversário receberia o placar e as submissões do outro.

**Exceção de processo:** a seção 16 exige concluir uma etapa antes da seguinte. O piloto (Etapa 0) e o GIF (Etapa 4) seguem pendentes, porque dependem de pessoas e de gravação. Seguir foi decisão do dono do projeto. O risco aceito é o piloto pedir mudanças no formato da partida.

## Decisão

### Isolamento entre jogadores
- Snapshot e SSE são **sempre de um jogador**. O barramento só sabe enviar a um usuário; não existe "enviar à partida".
- Do adversário, durante a partida, aparecem nome, "pronto" e o placar das rodadas **já fechadas**. Ao vivo, o placar diria quantos testes ele passou.
- No resultado aparecem placar, testes e tempo por rodada. Nunca o código, os nomes dos casos ou o feedback dele.

### Sala e início
- `POST /api/matches` com `mode: DUEL` abre a sala e gera um código de 128 bits. O link **é** a autorização para entrar, por isso não pode ser adivinhado. Ele some do snapshot no início.
- `GET /api/duels/{code}` só mostra; entrar é `POST /api/duels/{code}/join`. Uma pré-visualização de link não ocupa a vaga.
- `POST /start` significa "estou pronto". O segundo inicia a rodada 1 com o mesmo `starts_at` e `ends_at` para os dois.
- Antes do início, qualquer um dos dois cancela a sala (`CREATED → ABANDONED`). Não há resultado nem rating.

### Abandono (seção 12.2)
- Com a partida iniciada, quem fica vence por W.O. **se** tiver ao menos uma submissão `ACCEPTED`. Senão, a partida é anulada.
- W.O. conta no rating; partida anulada, não.

### Locks
Ordem única: partida, depois jogadores por id. A partida é travada com `FOR NO KEY UPDATE`. Com `FOR UPDATE` haveria deadlock: a submissão segura a linha do jogador e, ao inserir, a chave estrangeira pede um lock compartilhado na partida. Há teste que reproduz isso.

### Rating
- **Glicko-2** em Java puro (`arena-core`), conferido com o exemplo do artigo de Glickman. tau = 0,5, e cada duelo é um período de uma partida. A incerteza não cresce com a inatividade.
- Usa `double` com `StrictMath`. A regra do `BigDecimal` é do placar, e o rating nunca decide quem venceu.
- É gravado na **mesma transação** que encerra a partida. A PK de `rating_changes` impede aplicar duas vezes.
- Só vale em **kit competitivo** (ADR 0027). `matches.ranked` é copiado na criação: mudar o kit depois não muda o que valia.
- Só o próprio jogador vê o rating (ranking público está na seção 18).

## Alternativas consideradas

- **Filtrar os eventos no navegador:** o dado já teria vazado.
- **Contagem regressiva antes da rodada 1:** mais um estado na máquina, e os prazos iguais já garantem a justiça.
- **Entrar pelo GET do link:** robôs de pré-visualização ocupariam a vaga.
- **Anular todo abandono:** quem está perdendo desistiria para proteger o rating.

## Consequências

- O `api-tarefas` é de treino, então **nenhum duelo vale rating** até existir um kit competitivo.
- **Limitação:** desistir antes da primeira submissão do adversário anula a partida sem custo, como a 12.2 manda. Se virar abuso, rever na Etapa 7.
- **Limitação:** nada impede combinar resultados com outra conta. Sem ranking público, o incentivo é baixo.
