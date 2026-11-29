# 0022 — Runner isolado: Docker + gVisor, flag por flag

- **Status:** aceita (29/11/2026)
- **Data:** 29/11/2026
- **Afeta:** ESPEC seções 6.3, 11, 16 (Etapa 2). Substitui a parte de "permissões" da ADR 0018.

## Contexto

O código do jogador é **hostil até prova em contrário** (seção 11). A Etapa 2 precisava de um runner que o execute isolado, com testes automatizados para cada ataque da seção 11.4, sem escrever isolamento do zero (ADR 0008).

## Decisão

### Cada flag do `docker run` e o que ela impede

| Flag | O que impede | Ataque testado |
|---|---|---|
| `--runtime=runsc` | Escape via falha do kernel: o gVisor intercepta as syscalls num kernel em espaço de usuário, e o jogador nunca fala direto com o kernel do host | todos (no CI) |
| `--network=none` | Exfiltrar dados, baixar código, atacar terceiros a partir do servidor | `network` |
| `--read-only` | Alterar o sistema de arquivos do container (instalar ferramentas, persistir algo) | `filesystem` |
| `--tmpfs /tmp:rw,size=16m,noexec` | Único lugar gravável: pequeno (não enche o disco) e sem execução (o que for gravado não roda) | `filesystem` |
| `--memory=256m --memory-swap=256m` | Esgotar a memória do host. Swap igual à memória = **zero** swap extra | `memory` |
| `--cpus=0.5` | Um jogador monopolizar a CPU e atrasar a fila | — |
| `--pids-limit=64` | Fork bomb | `fork-bomb` |
| `--cap-drop=ALL` | Usar capabilities do Linux (montar, mudar dono de arquivos, raw sockets...) | `privileges` |
| `--security-opt=no-new-privileges` | Ganhar privilégio via binário setuid | `privileges` |
| `--user=10001:10001` | Rodar como root dentro do container | `privileges` |
| `--ulimit nofile=64:64` | Esgotar descritores de arquivo | — |
| `-v <job>:/app:ro` | Ler qualquer coisa além do próprio código, ou alterá-lo | `filesystem`, `hidden-tests` |
| `--rm` + labels `arena.job`/`arena.worker` | Container sobrando: o `OrphanReaper` remove os do worker na inicialização | todos (`@AfterEach`) |
| `-e` só com as 4 variáveis do ADR 0016 | Vazar o ambiente do worker (credenciais, tokens) | `secrets` |

Os testes ocultos **nunca** entram no container: o harness roda no worker e só envia comandos (teste `hidden-tests`). Os limites de recurso vêm do `kit.yaml`; as flags de isolamento são fixas no código.

### Trava de runtime inseguro
Sem `runsc` registrado no daemon, o runner **recusa** rodar. Com `ARENA_ALLOW_INSECURE_RUNTIME=true` (só desenvolvimento) ele usa runc e loga um aviso em vermelho a cada job.

### Imagem
`sandbox/python/Dockerfile`: `python:3.12-slim` **fixada por digest**, sem pip/ensurepip, usuário 10001 sem shell, variáveis do ADR 0016.

### Pasta do job (substitui a ADR 0018 nesse ponto)
A ADR 0018 propunha um grupo `arena-sandbox` (gid 10001). Há uma solução mais simples e igualmente segura:
- `<base>` (ex.: `/tmp/arena`) com modo **0700**: nenhum outro usuário do host atravessa a pasta;
- pasta do job com 0755 e arquivos com 0644: o uid 10001 do container lê pelos bits de "outros".

O daemon (root) resolve o bind mount, então o container nunca precisa atravessar `<base>`. Não há grupo para criar nem membros para gerenciar.

### Validação do zip no `arena-core`
A validação do zip fica no `arena-core` (`SubmissionExtractor`) porque a API (Etapa 3) precisa recusar a submissão **antes** de enfileirar. O zip é lido pelo central directory com um parser próprio: o `java.util.zip` não expõe os atributos de symlink, e ler os cabeçalhos locais abriria espaço para "zip confusion".

### Módulo `arena-sandbox`
A seção 11.4 previa os testes de ataque em `arena-worker`, mas o worker só nasce na Etapa 3. O runner e os testes de ataque ficaram num módulo próprio, `backend/arena-sandbox`, do qual o worker vai depender. O `arena-core` continua sem nada de Docker.

### CLI
O sandbox passou a ser o **padrão**. `--trusted` roda localmente. Pastas e zips passam pelo mesmo `SubmissionExtractor`.

### CI
O GitHub Actions instala o gVisor e roda os testes com `ARENA_REQUIRE_SANDBOX=true` e `ARENA_REQUIRE_GVISOR=true`: lá, um teste de ataque pulado vira **falha**.

## Alternativas consideradas

- **Biblioteca docker-java:** mais uma dependência e menos transparência que o CLI (seção 11.2).
- **`docker cp` em vez de bind mount:** evita a questão de permissões, mas não funciona bem com `--read-only`.
- **Grupo `arena-sandbox` (ADR 0018):** funciona, mas exige configuração extra do host sem ganho de segurança.
- **Testes de ataque só em produção:** tarde demais; o CI é a prova.

## Consequências

- No Windows/Docker Desktop os testes de ataque rodam com runc (`ARENA_ALLOW_INSECURE_RUNTIME=true`). Isso prova as flags, mas não o gVisor. **A prova com gVisor é o CI.**
- Comportamentos que podem diferir sob gVisor (errno de leitura só, `CapEff` em `/proc`, `pids-limit`) estão cobertos por teste. Se o CI falhar num deles, o teste está fazendo o seu trabalho.

## Observado no CI com gVisor (29/11/2026)

A primeira execução com gVisor expôs duas diferenças entre o Docker Desktop (runc) e o Linux com gVisor. Nenhuma das duas era falha de isolamento:

1. **Gravar em `/app` → `EACCES (13)`, não `EROFS (30)`.** No Linux o kernel confere as permissões do arquivo antes da montagem, e os arquivos do job não são graváveis pelo uid 10001. São **dois bloqueios independentes**. O teste agora monta uma cópia com modo 0777 para provar o `:ro` sozinho (EROFS).
2. **Fork bomb sob gVisor: o sandbox inteiro é encerrado após ~17 forks** (`CRASHED`), em vez de o `fork()` falhar com EAGAIN no 63º, como no runc. As tarefas do jogador vivem dentro do kernel do gVisor, e o `--pids-limit` do host conta as **threads do próprio gVisor**. O ataque é contido do mesmo jeito: o host segue normal e o job seguinte roda. O teste registra cada fork no stderr e exige menos de 64 em qualquer desfecho.

**Consequência para os kits:** sob gVisor, um programa do jogador consegue bem menos que 64 processos. Isso não afeta o kit `api-tarefas` (a referência faz 26/26 com gVisor no CI). Um kit futuro que precise de `multiprocessing` ou de muitas threads terá de calibrar `pids` no `kit.yaml` e validar com gVisor.
- O host do worker precisa de Docker com `runsc` registrado (checklist da Etapa 7).
