# 0017 — O worker roda no host, fora do Docker Compose

- **Status:** aceita (29/11/2026)
- **Data:** 29/11/2026
- **Afeta:** ESPEC seções 5, 6.3, 11.2, 11.3, 16 (Etapas 2, 3 e 7)

## Contexto

A v1.0 colocava o worker no `docker-compose.yml`, mas o worker sobe os sandboxes chamando o Docker CLI. Isso gera dois problemas:

1. **Socket do Docker dentro do container.** Para chamar o Docker de dentro de um container, é preciso montar `/var/run/docker.sock`. Quem acessa esse socket consegue subir um container privilegiado montando `/` do host: **na prática, é root no host**. Era o ponto mais sensível da arquitetura e não estava documentado.
2. **Caminhos de bind mount.** Em `-v /tmp/arena/<job_id>:/app:ro`, o daemon resolve o caminho **no host**, não dentro do container do worker. Os arquivos que o worker extraiu dentro do próprio container não apareceriam no sandbox.

## Decisão

- O **worker roda como processo no host** (em dev: `mvn spring-boot:run` ou `java -jar`; em produção: serviço `systemd` com usuário próprio `arena-worker`).
- O Docker Compose sobe só **PostgreSQL e arena-api**.
- O usuário `arena-worker` tem acesso ao daemon Docker (grupo `docker`). Isso é **equivalente a root** e fica registrado como risco aceito: a máquina do worker deve ser dedicada e não rodar mais nada sensível.

## Alternativas consideradas

- **Worker no Compose com o socket montado e volume compartilhado no mesmo caminho dos dois lados.** Funciona, mas esconde o risco do socket atrás de configuração.
- **Docker rootless ou Podman.** Reduz o impacto de uma falha no worker. É uma boa evolução para a Etapa 7, mas aumenta a complexidade de instalação (e a compatibilidade com o gVisor precisa ser verificada).
- **Docker-in-Docker.** Exige um container privilegiado, o que é pior.

## Consequências

- O `README` documenta dois passos: `docker compose up` (banco + API) e subir o worker.
- No Windows (ambiente do Arthur), o worker roda no host e fala com o Docker Desktop. Como o gVisor não roda ali, o dev usa `ARENA_ALLOW_INSECURE_RUNTIME=true`. Os testes de ataque valem de verdade no **CI Linux com gVisor** (ver Etapa 2).
