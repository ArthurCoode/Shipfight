# Deploy do Shipfight

Uma máquina **dedicada**: o acesso do worker ao Docker equivale a root (ADR 0017). Requisitos: Linux x86_64, Docker, [gVisor](https://gvisor.dev/docs/user_guide/install/), JDK 21, um domínio apontando para o servidor e só as portas 22, 80 e 443 abertas.

Estes passos ainda não foram executados num VPS. A pilha web + API + banco foi testada localmente com HTTPS; o serviço do systemd, não.

```bash
# 1. gVisor registrado no Docker (o worker recusa iniciar sem ele)
docker info --format '{{json .Runtimes}}' | grep runsc

# 2. Web, API e banco
cp deploy/.env.example deploy/.env && chmod 600 deploy/.env     # preencha
docker compose -f deploy/compose.prod.yml --env-file deploy/.env up -d --build

# 3. Worker
docker build -t arena-sandbox-python:3.12 sandbox/python
docker build -t arena-sandbox-node:24 sandbox/node
docker build -t arena-sandbox-java:25 sandbox/java
docker build -t arena-sandbox-php:8.4 sandbox/php
(cd backend && ./mvnw -DskipTests package -pl arena-worker -am)
sudo useradd --system --no-create-home --shell /usr/sbin/nologin arena-worker
sudo install -D -m 644 backend/arena-worker/target/arena-worker.jar /opt/shipfight/arena-worker.jar
sudo install -d -m 700 /etc/shipfight
sudo install -m 600 /dev/null /etc/shipfight/worker.env         # ARENA_DB_PASSWORD, ARENA_KITS_DIR, ARENA_DAILY_SECRET
sudo cp deploy/shipfight-worker.service /etc/systemd/system/
sudo systemctl daemon-reload && sudo systemctl enable --now shipfight-worker

# 4. Backup diário (copie o resultado para fora da máquina)
sh deploy/backup.sh /var/backups/shipfight

# 5. Alertas a cada 5 minutos (crontab do root). Sem problema, o script não diz nada.
#    O tópico do ntfy funciona como senha: use um nome longo e aleatório.
*/5 * * * * SHIPFIGHT_DOMAIN=seu.dominio SHIPFIGHT_ALERT_URL=https://ntfy.sh/<tópico> /opt/shipfight/deploy/check.sh
```

## Beta fechado

O cadastro exige convite (`ARENA_INVITE_ONLY=true` é o padrão do compose). Tudo pelo `deploy/admin.sh`, no servidor:

```bash
deploy/admin.sh invite "Ana (piloto)"     # código de uso único, 14 dias; mande por mensagem direta
deploy/admin.sh invites                   # quais foram usados
SHIPFIGHT_URL=https://seu.dominio deploy/admin.sh reset ana@exemplo.com   # link de 1 hora
deploy/admin.sh reports                   # relatos enviados pelo botão "Relatar problema"
```

Os códigos e links aparecem uma vez só: o banco guarda o hash. Decisões em `docs/decisions/0031-beta-pratica-conta-e-operacao.md`.

Parar toda execução de código de jogador: `sudo systemctl stop shipfight-worker`. Os envios ficam na fila.

**Nunca** defina `ARENA_ALLOW_INSECURE_RUNTIME` nem `ARENA_ROUND_DURATION_OVERRIDE` em produção.

Restaurar, com a API e o worker parados:

```bash
docker compose -p shipfight exec -T postgres pg_restore -U arena -d arena --clean --if-exists < arquivo.dump
```

Auditoria: `docker compose -p shipfight logs api | grep arena.audit`.

Antes de abrir a convidados: a revisão de segurança (`docs/security-review.md`, fora do repositório).
