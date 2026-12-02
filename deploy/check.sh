#!/bin/sh
# Alertas do beta (ADR 0031). Rode pelo cron a cada 5 minutos, como root:
#
#   */5 * * * * SHIPFIGHT_ALERT_URL=https://ntfy.sh/<tópico-secreto> /opt/shipfight/deploy/check.sh
#
# Sem problema: não imprime nada e não avisa. Com problema: imprime, sai com 1 e avisa no
# SHIPFIGHT_ALERT_URL (POST com o texto puro: serve para o ntfy; SHIPFIGHT_ALERT_FORMAT=slack ou
# discord manda JSON). O mesmo alerta só se repete depois de 1 hora, para não virar ruído.
#
# Variáveis (todas com padrão para o servidor descrito em deploy/README.md):
#   SHIPFIGHT_DOMAIN       endereço público, para conferir se o site responde
#   SHIPFIGHT_DAILY_DIR    pasta dos desafios diários      (/var/lib/shipfight/daily)
#   SHIPFIGHT_BACKUP_DIR   pasta do deploy/backup.sh       (/var/backups/shipfight)
#   SHIPFIGHT_METRICS      métricas do worker              (http://127.0.0.1:8081/actuator/prometheus)
#   SHIPFIGHT_STATE        estado entre execuções          (/var/lib/shipfight/check)
#   SHIPFIGHT_PSQL         comando do psql (o mesmo do deploy/admin.sh)
set -u

DAILY="${SHIPFIGHT_DAILY_DIR:-/var/lib/shipfight/daily}"
BACKUPS="${SHIPFIGHT_BACKUP_DIR:-/var/backups/shipfight}"
METRICS="${SHIPFIGHT_METRICS:-http://127.0.0.1:8081/actuator/prometheus}"
STATE="${SHIPFIGHT_STATE:-/var/lib/shipfight/check}"
PSQL="${SHIPFIGHT_PSQL:-docker compose -p shipfight exec -T postgres psql -U arena -d arena}"
ZONE="America/Sao_Paulo" # a mesma do DailyCatalog: o dia vira à meia-noite de Brasília

mkdir -p "$STATE"
problems=""
problem() {
    problems="${problems}- $1
"
}
query() {
    $PSQL -X -q -t -A -v ON_ERROR_STOP=1 -c "$1" 2>/dev/null
}

# 1. Worker: sem ele, nenhum código roda e o bot não publica.
if command -v systemctl >/dev/null 2>&1 && ! systemctl is-active --quiet shipfight-worker; then
    problem "worker parado (systemctl status shipfight-worker)"
fi

# 2. Site no ar, pelo mesmo caminho que o jogador usa.
if [ -n "${SHIPFIGHT_DOMAIN:-}" ] && ! curl -fsS -o /dev/null --max-time 10 "https://$SHIPFIGHT_DOMAIN/api/kits"; then
    problem "https://$SHIPFIGHT_DOMAIN/api/kits não respondeu"
fi

# 3. Desafios: hoje tem de ter 15; a partir das 20h, amanhã também (o bot tenta a cada 10 min).
today="$(TZ=$ZONE date +%F)"
hour="$(TZ=$ZONE date +%H)"
count() {
    find "$DAILY/$1" -mindepth 1 -maxdepth 1 -type d -name 'd*' 2>/dev/null | wc -l | tr -d ' '
}
[ "$(count "$today")" -ge 15 ] || problem "desafios de hoje ($today): $(count "$today") de 15"
if [ "$hour" -ge 20 ]; then
    tomorrow="$(TZ=$ZONE date -d tomorrow +%F 2>/dev/null || TZ=$ZONE date -v+1d +%F)"
    [ "$(count "$tomorrow")" -ge 15 ] || problem "desafios de amanhã ($tomorrow) ainda não publicados: $(count "$tomorrow") de 15"
fi

# 4. Falha do bot: o contador só cresce enquanto o worker vive; compara com a última leitura.
failures="$(curl -fsS --max-time 5 "$METRICS" 2>/dev/null | awk '/^arena_daily_failures_total/ { s += $2 } END { printf "%d", s }')"
if [ -n "$failures" ]; then
    last="$(cat "$STATE/daily_failures" 2>/dev/null || echo 0)"
    [ "$failures" -gt "$last" ] && problem "o bot falhou ao gerar ou provar desafios ($failures falhas desde que o worker subiu; veja journalctl -u shipfight-worker)"
    echo "$failures" > "$STATE/daily_failures"
fi

# 5. Fila: um envio que vale ponto esperando mais de 30 s (prática não conta: vai no fim da fila).
wait="$(query "SELECT coalesce(floor(extract(epoch FROM now() - min(created_at))), 0) FROM evaluation_jobs WHERE status = 'PENDING' AND priority = 0")"
if [ -z "$wait" ]; then
    problem "banco não respondeu"
elif [ "$wait" -gt 30 ]; then
    problem "envio esperando há ${wait} s na fila"
fi

# 6. Backup de hoje (o cron do deploy/backup.sh roda uma vez por dia).
if [ -d "$BACKUPS" ] && [ -z "$(find "$BACKUPS" -name 'shipfight-*.dump' -mmin -1560 2>/dev/null | head -1)" ]; then
    problem "nenhum backup nas últimas 26 h em $BACKUPS"
fi

# 7. Disco: o Postgres e os workspaces dos jobs param quando ele enche.
used="$(df -P / | awk 'NR == 2 { v = $(NF - 1); gsub("%", "", v); print v }')"
[ "${used:-0}" -ge 90 ] && problem "disco com ${used}% de uso"

# 8. Relato novo de jogador: não é defeito, mas durante o beta cada um deve ser lido no mesmo dia.
reports="$(query "SELECT coalesce(max(id), 0) FROM reports")"
if [ -n "$reports" ]; then
    seen="$(cat "$STATE/reports" 2>/dev/null || echo "$reports")"
    [ "$reports" -gt "$seen" ] && problem "$((reports - seen)) relato(s) novo(s): deploy/admin.sh reports"
    echo "$reports" > "$STATE/reports"
fi

[ -z "$problems" ] && exit 0

text="Shipfight $(hostname):
$problems"
printf '%s' "$text"

# Mesmo texto há menos de 1 hora: não avisa de novo.
digest="$(printf '%s' "$problems" | sha256sum | cut -c1-16)"
if [ -n "${SHIPFIGHT_ALERT_URL:-}" ] && [ -z "$(find "$STATE" -name "sent-$digest" -mmin -60 2>/dev/null)" ]; then
    escaped="$(printf '%s' "$text" | sed 's/\\/\\\\/g; s/"/\\"/g' | awk '{ printf "%s\\n", $0 }')"
    case "${SHIPFIGHT_ALERT_FORMAT:-text}" in
    slack) curl -fsS --max-time 10 -H 'Content-Type: application/json' -d "{\"text\":\"$escaped\"}" "$SHIPFIGHT_ALERT_URL" >/dev/null ;;
    discord) curl -fsS --max-time 10 -H 'Content-Type: application/json' -d "{\"content\":\"$escaped\"}" "$SHIPFIGHT_ALERT_URL" >/dev/null ;;
    *) curl -fsS --max-time 10 -H 'Title: Shipfight' -d "$text" "$SHIPFIGHT_ALERT_URL" >/dev/null ;;
    esac && touch "$STATE/sent-$digest"
    find "$STATE" -name 'sent-*' -mmin +120 -delete 2>/dev/null
fi
exit 1
