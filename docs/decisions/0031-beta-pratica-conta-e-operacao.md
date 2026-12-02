# 0031 — Beta: testar antes de enviar, concluir rodada, contas e operação

- **Status:** aceita (01/12/2026)
- **Data:** 01/12/2026
- **Afeta:** ESPEC seções 9, 10, 11, 13, 14 e 16; `docs/beta.md`

## Contexto

O `docs/beta.md` listou o que faltava para pôr gente de fora no Shipfight. Os principais:

- o jogador recebia os testes públicos em `.jsonl`, mas nenhuma ferramenta para rodá-los;
- quem terminava cedo esperava o relógio;
- o cadastro era aberto, e não havia como redefinir senha, excluir a conta ou relatar um problema;
- nada avisava o organizador quando algo quebrava.

Não há servidor de e-mail, e o beta é pequeno: as respostas abaixo dispensam e-mail de propósito.

## Decisão

### Testar antes de enviar
`POST /api/matches/{id}/rounds/{n}/practice` roda os testes **públicos** das rodadas 1..N no mesmo sandbox, pela mesma fila. Como o jogador já tem esses casos, a resposta mostra tudo: enviado, esperado, recebido e o stderr.

- Fica em `submissions` com o status `PRACTICE`. Placar, W.O., fantasma e "último envio" filtram `ACCEPTED`, então o teste nunca pontua.
- Não conta nas 10 tentativas; tem limite próprio de 20 por rodada.
- Vai para o fim da fila (`evaluation_jobs.priority = 1`): um envio que vale ponto nunca espera um teste.
- Um teste novo cancela o anterior ainda na fila, sem tocar no envio que vale ponto.
- O diagnóstico só é gravado (`test_case_results.detail`) quando o job é de prática. Num envio que vale ponto, o caso é oculto, e gravar o detalhe revelaria o teste (ADR 0023).

### Concluir rodada
`POST /api/matches/{id}/rounds/{n}/finish` grava `match_players.finished_round`. Depois disso o jogador não envia mais nada naquela rodada.

- **Partida solo:** o prazo vira "agora", e o agendador fecha a rodada no ciclo seguinte.
- **Duelo:** a rodada só fecha quando os dois concluem. O adversário vê que você concluiu, mas não o seu placar.

A tela exige ao menos um envio antes de oferecer o botão.

### Cadastro por convite
Com `ARENA_INVITE_ONLY=true` (o padrão em produção), o cadastro exige um código de uso único criado por `deploy/admin.sh invite`.

- O banco guarda só o SHA-256 do código.
- O convite é marcado como usado na mesma transação do cadastro: dois cadastros simultâneos com o mesmo código resultam em um 201 e três 403 (teste).
- Convite recusado desfaz o cadastro.

### Senha
- **Redefinição:** `deploy/admin.sh reset <email>` gera um link que vale uma vez, por 1 hora. O token vai depois do `#`, então o navegador não o envia ao servidor e ele não cai em log nem no Referer.
- **Troca:** pede a senha atual.

Trocar a senha, redefini-la ou excluir a conta incrementa `users.session_version`. O `SessionVersionFilter` compara essa versão com a guardada na sessão e devolve 401 às sessões antigas. A sessão que trocou a senha continua válida.

### Excluir conta
Pede a senha e só é aceita sem partidas em aberto.

- Apaga e-mail, nome e o conteúdo de todo zip enviado.
- O registro do usuário fica, com o nome "Conta excluída", porque as partidas fazem parte do histórico do adversário.
- O e-mail fica livre para um novo cadastro.

### Relatos e alertas
- **Relatos:** `POST /api/reports` grava a mensagem, a página e a partida, que só é registrada quando é do próprio jogador. O organizador lê com `deploy/admin.sh reports`.
- **Alertas:** `deploy/check.sh` roda no cron e avisa por webhook (ntfy, Slack ou Discord) nestes casos:
  - worker parado;
  - site fora do ar;
  - menos de 15 desafios hoje, ou amanhã depois das 20h;
  - falha do bot;
  - envio esperando mais de 30 s na fila;
  - nenhum backup em 26 h;
  - disco acima de 90%;
  - relato novo.

  O mesmo alerta não se repete em menos de 1 hora.
- **Logs:** os containers de produção passam a ter logs de tamanho limitado (5 × 10 MB). Os da API guardam IPs e não podem crescer sem fim.

## Alternativas consideradas

- **Redefinição por e-mail:** exige servidor de e-mail, domínio verificado e proteção contra abuso. Para 15 convidados, o organizador gerar o link resolve.
- **Lista de e-mails autorizados em vez de convite:** obriga o convidado a usar aquele e-mail e guarda e-mails de quem nunca entrou.
- **Testar no navegador (Pyodide e similares):** cinco linguagens, comportamento diferente do sandbox e um bundle enorme. O sandbox real dá a mesma resposta da avaliação.
- **Mostrar o diagnóstico também nos envios que valem ponto:** eles rodam os casos ocultos, e o diagnóstico revelaria o teste. A prática roda só casos públicos, por construção.
- **Prometheus e Alertmanager:** mais dois serviços para manter durante um beta de duas semanas. As métricas continuam expostas para quando houver.

## Consequências

- O sandbox passa a receber mais execuções, até 20 testes por jogador e rodada. A prioridade protege a fila dos envios, mas um pico de testes ainda ocupa o worker.
- Testes ainda na fila quando a rodada fecha rodam mesmo assim e não afetam nada.
- Sem e-mail, o organizador vira o caminho da redefinição. Ao passar de algumas dezenas de pessoas, isso precisa de e-mail de verdade.
- O texto de `/privacidade` descreve o que o código faz. Mudou o código, muda o texto.
