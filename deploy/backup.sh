#!/bin/sh
# Backup do PostgreSQL. Uso: deploy/backup.sh /var/backups/shipfight  (cron diário)
# Guarda 14 dias. Copie para FORA da máquina: um backup no mesmo disco não é backup.
set -eu
dir="${1:?informe a pasta de destino}"
umask 077
mkdir -p "$dir"
file="$dir/shipfight-$(date -u +%Y%m%dT%H%M%SZ).dump"
# Grava com outro nome e só renomeia no sucesso: um dump pela metade nunca parece completo.
docker compose -p shipfight exec -T postgres pg_dump -U arena -d arena -Fc > "$file.part"
docker compose -p shipfight exec -T postgres pg_restore --list < "$file.part" > /dev/null
mv "$file.part" "$file"
find "$dir" -name 'shipfight-*.dump' -mtime +14 -delete
echo "$file"
