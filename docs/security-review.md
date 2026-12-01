# Revisão de segurança (Etapa 7)

Checklist da seção 11 e das rotas. A coluna "Prova" aponta o teste automatizado ou a verificação feita. Esta revisão foi preparada por IA e **ainda não foi assinada**: o responsável precisa conferir e assinar no fim.

## Sandbox (seções 11.1 a 11.4)

| Item | Estado | Prova |
|---|---|---|
| Todas as flags de isolamento, fixas no código | ok | `DockerSandboxLauncherTest` |
| Os ataques da 11.4 | ok, com gVisor no CI | `AttackTest`, `SubmissionExtractorTest`, `HarnessTest` |
| `/tmp` é o único lugar gravável | **corrigido** (`/dev/shm`) | `AttackTest` (`shm_write`) |
| Saída hostil não chega ao disco do host | **corrigido** | flag em `DockerSandboxLauncherTest` |
| Sem gVisor o worker recusa iniciar | ok | `SandboxRuntimeTest` |
| Sem socket, credenciais ou ambiente do worker no container | ok | `DockerSandboxLauncherTest`, `AttackTest` |
| Testes ocultos fora do container | ok | `AttackTest` |
| Pasta do job apagada, permissões | ok | `JobWorkspaceTest` |
| Órfãos removidos após queda | **corrigido**, depende de `ARENA_WORKER_ID` | revisão de código |

## API (seção 11.5)

| Item | Estado | Prova |
|---|---|---|
| Toda rota classificada; intruso recebe 404; sem login, 401; POST sem CSRF, 403 | ok | `RouteAuthorizationTest` |
| Adversário não vê placar ao vivo, submissões nem SSE do outro | ok | `DuelTest`, `DuelSseHttpTest` |
| 30 req/min por usuário, 10 submissões por rodada | **corrigido** (não havia o primeiro) | `HardeningHttpTest`, `SubmissionTest` |
| Força bruta no login, IP forjado | **corrigido** | `RateLimiterTest`, `HardeningHttpTest` |
| Tetos de SSE, salas, partidas e atrasadas | **corrigido** | `HardeningHttpTest`, `DuelTest`, `SubmissionTest` |
| Logout encerra o SSE | **corrigido** | `HardeningHttpTest` |
| Senha acima de 72 bytes | **corrigido** (era erro 500) | `AuthTest` |
| Headers e CSP | **corrigido** | `HardeningHttpTest`; frontend em Chrome, sem violações |
| Métricas fora da porta pública | **corrigido** | `HardeningHttpTest` |
| Auditoria sem dado pessoal | **criado** | `HardeningHttpTest` |
| stderr e conteúdo dos ocultos nunca saem | ok | `MatchFlowTest`, `SseHttpTest` |
| Enunciado sem HTML ativo | ok | `markdown.spec.ts` |

## Riscos aceitos

- O acesso do worker ao Docker equivale a root: máquina dedicada (ADR 0017).
- Cadastro revela se um e-mail existe; sem verificação de e-mail nem recuperação de senha.
- Limites e sessões em memória: valem para uma instância da API.
- Desistir antes da primeira submissão do adversário anula o duelo sem custo.
- API e worker compartilham o usuário do banco.

## Pendente, só com o VPS

- [ ] `docker info` mostra `runsc`, e o worker sobe **sem** `ARENA_ALLOW_INSECURE_RUNTIME`.
- [ ] `AttackTest` rodado na própria máquina, com `ARENA_REQUIRE_GVISOR=true`.
- [ ] Só as portas 22, 80 e 443 respondem de fora.
- [ ] HTTPS válido e cookies `Secure`.
- [ ] Worker reiniciado no meio de um job: job retomado e container órfão removido.
- [ ] Backup diário copiado para fora da máquina e **restauração testada**.

## Assinatura

Revisado por: ____________________  Data: ____/____/______
