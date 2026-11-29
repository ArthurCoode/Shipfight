# 0015 — Enunciado e testes públicos liberados por rodada, via partida

- **Status:** aceita (29/11/2026)
- **Data:** 29/11/2026
- **Afeta:** ESPEC seções 7, 14.2, 14.3

## Contexto

Na v1.0, `GET /api/kits/{kitId}/starter.zip` entregava "starter + testes públicos", ou seja, os `.jsonl` públicos das 3 rodadas. Ao mesmo tempo, o enunciado da rodada só era liberado quando ela começava (403 antes). Bastava abrir o `round-3.jsonl` para ver `update_status`, `TITLE_TOO_LONG` e o trim antes da hora, e o 403 do enunciado não protegia nada.

Além disso, a rota `GET /api/kits/{kitId}/rounds/{n}/spec` dependia do estado de uma partida que não aparecia na URL. Com duas partidas abertas, a API não saberia qual consultar.

## Decisão

1. `GET /api/kits/{kitId}/starter.zip` passa a conter **só** `starter/`, sem nenhum teste.
2. O enunciado e os testes públicos de uma rodada ficam pendurados na **partida**:
   - `GET /api/matches/{id}/rounds/{n}/spec` (Markdown)
   - `GET /api/matches/{id}/rounds/{n}/public-tests` (`.jsonl`)
   Os dois respondem `403` enquanto a rodada `n` não começou e `404` se o usuário não participa da partida.

## Alternativas consideradas

- **Tornar todos os enunciados públicos e remover o 403.** É mais simples, mas acaba com a surpresa das rodadas, que é parte da proposta do jogo.
- **Manter a rota em `/kits` passando `?matchId=`.** Funciona, mas a autorização depende de um parâmetro opcional, o que facilita esquecer a checagem.

## Consequências

- A autorização fica num lugar só (o recurso partida), o que facilita a revisão da Etapa 7.
- Na Etapa 0 (piloto manual), o organizador entrega os arquivos de cada rodada na hora certa.
