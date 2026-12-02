# Beta fechado

> **Status:** em preparação. Nenhum item desta página foi executado ainda, salvo os marcados.

## O que o beta precisa responder

1. Um dev que nunca viu o Shipfight consegue jogar **sem ajuda**?
2. O enunciado gerado a partir das regras é claro para pessoas?
3. A dificuldade corresponde à faixa (Júnior, Pleno, Sênior)?
4. O sistema aguenta gente real: fila, sandbox com gVisor, virada do dia?

O que o beta **não** mede: rating. Todos os desafios são de treino (ADR 0027 e 0030).

## Fases

| Fase | Quem | Onde | Duração | Passa quando |
|---|---|---|---|---|
| **A. Piloto assistido** | 4 a 6 pessoas, observadas | chamada, máquina do organizador | 1 ou 2 sessões | 4 de 5 enviam a primeira solução própria sem ajuda |
| **B. Beta fechado** | 10 a 15 convidados | VPS | 2 semanas | critérios de sucesso abaixo |
| **C. Beta ampliado** | até 50 | VPS | 2 semanas | decidido com os dados da B |

A fase A roda no Windows sem gVisor: só com pessoas de confiança, porque o código delas executa na máquina.

## Portões de entrada da fase B

Código:
- [ ] Desafios diários: cinco sabotagens recusadas, suíte completa e CI com gVisor verdes
- [ ] PRs do redesenho e dos desafios diários na `main`
- [ ] Cadastro restrito a convidados (hoje é **aberto**)
- [ ] Jogador consegue testar antes de enviar (hoje só com os `.jsonl`, sem ferramenta)
- [ ] "Concluir rodada", para não esperar o relógio
- [ ] Canal para relatar problema de dentro do jogo
- [ ] Excluir a própria conta; aviso de privacidade
- [ ] Redefinição de senha, ao menos manual pelo organizador

Operação:
- [ ] VPS dedicado com gVisor, domínio e HTTPS (`deploy/README.md`)
- [ ] Os 6 itens "só com o VPS" do `security-review.md`, e a assinatura
- [ ] Backup diário fora da máquina, com restauração testada
- [ ] Alerta quando `arena_daily_failures_total` subir, quando faltar o dia seguinte ou a fila passar de 30 s
- [ ] `AttackTest` e a prova dos 15 desafios executados no próprio VPS

## Critérios de sucesso da fase B

| Medida | Meta | Fonte |
|---|---|---|
| Convidados que enviam uma solução própria | 70% | `submissions` com zip diferente do starter |
| Partidas iniciadas que terminam | 60% | `matches` |
| Voltam em outro dia | 40% | `matches` |
| Enunciado claro (1 a 5) | média 4 | formulário |
| Espera na fila, p95 | 10 s | `arena_queue_wait_seconds` |
| Dias com 15 desafios à meia-noite | 14 de 14 | `arena_daily_published_total` |
| Placar contestado com razão | 0 | relatos |

## Parar imediatamente se

- houver suspeita de escape do sandbox ou acesso a dados de outro jogador;
- uma mesma submissão receber placares diferentes;
- um desafio publicado tiver teste errado (tirar do ar e anular as partidas dele).

Como parar: `sudo systemctl stop shipfight-worker` interrompe toda execução de código de jogador. Os envios ficam na fila.

## Perguntas aos convidados

1. Em que momento você não soube o que fazer?
2. Algum enunciado foi ambíguo? Qual regra?
3. A dificuldade bateu com a faixa que você escolheu?
4. O tempo das rodadas foi curto, bom ou longo?
5. O resultado pareceu justo?
6. Voltaria amanhã? O que faria você voltar?

## Registro

| Data | Fase | Participantes | O que aprendemos | Ação |
|---|---|---|---|---|
| | | | | |
