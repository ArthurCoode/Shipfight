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
```

**Nunca** defina `ARENA_ALLOW_INSECURE_RUNTIME` nem `ARENA_ROUND_DURATION_OVERRIDE` em produção.

Restaurar, com a API e o worker parados:

```bash
docker compose -p shipfight exec -T postgres pg_restore -U arena -d arena --clean --if-exists < arquivo.dump
```

Auditoria: `docker compose -p shipfight logs api | grep arena.audit`.

Antes de abrir a convidados: [`docs/security-review.md`](../docs/security-review.md).
