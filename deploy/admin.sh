#!/bin/sh
# Administração do beta (ADR 0031). Roda no servidor, ao lado do compose.
#
#   deploy/admin.sh invite [nota] [dias]   cria um convite de uso único (padrão: 14 dias)
#   deploy/admin.sh invites                lista os convites (só a nota e o estado; o código não fica guardado)
#   deploy/admin.sh reset <email>          cria um link de redefinição de senha válido por 1 hora
#   deploy/admin.sh reports [n]            mostra os últimos n relatos (padrão: 20)
#
# O código do convite e o link aparecem UMA vez, aqui: o banco guarda só o hash SHA-256.
# Mande-os por um canal privado (mensagem direta), nunca num grupo.
#
# Variáveis: SHIPFIGHT_URL (endereço público, obrigatório para "reset") e SHIPFIGHT_PSQL
# (comando do psql; padrão: o Postgres do compose de produção).
set -eu

PSQL="${SHIPFIGHT_PSQL:-docker compose -p shipfight exec -T postgres psql -U arena -d arena}"

# Valores do usuário entram como variáveis do psql (:'nome'), nunca concatenados no SQL.
sql() {
    $PSQL -X -q -v ON_ERROR_STOP=1 "$@"
}

secret() {
    # 24 bytes aleatórios em base64url: 32 caracteres, sem "+", "/" ou "=".
    head -c 24 /dev/urandom | base64 | tr '+/' '-_' | tr -d '=\n'
}

sha() {
    printf '%s' "$1" | sha256sum | cut -c1-64
}

cmd="${1:-}"
[ $# -gt 0 ] && shift
case "$cmd" in
invite)
    note="${1:-}"
    days="${2:-14}"
    case "$days" in *[!0-9]* | '') echo "dias deve ser um número" >&2; exit 2 ;; esac
    code="$(secret)"
    sql -v hash="$(sha "$code")" -v note="$note" -v days="$days" <<'SQL'
INSERT INTO invites (code_hash, note, expires_at)
VALUES (:'hash', NULLIF(:'note', ''), now() + make_interval(days => :'days'::int));
SQL
    echo "Convite (vale uma vez, por $days dias):"
    echo "$code"
    ;;
invites)
    sql -P pager=off <<'SQL'
SELECT coalesce(note, '-') AS nota, created_at::date AS criado,
       CASE WHEN used_by IS NOT NULL THEN 'usado em ' || used_at::date
            WHEN expires_at < now() THEN 'vencido'
            ELSE 'livre até ' || expires_at::date END AS estado
FROM invites ORDER BY created_at DESC;
SQL
    ;;
reset)
    email="${1:?informe o e-mail}"
    url="${SHIPFIGHT_URL:?defina SHIPFIGHT_URL, por exemplo https://shipfight.dev}"
    token="$(secret)"
    found="$(sql -t -A -v hash="$(sha "$token")" -v email="$email" <<'SQL'
INSERT INTO password_resets (token_hash, user_id, expires_at)
SELECT :'hash', id, now() + interval '1 hour' FROM users
WHERE lower(email) = lower(:'email') AND deleted_at IS NULL
RETURNING 1;
SQL
)"
    if [ -z "$found" ]; then
        echo "nenhuma conta ativa com esse e-mail" >&2
        exit 1
    fi
    # O token vai depois do "#": o navegador não o envia ao servidor, então não cai em log.
    echo "Link de redefinição (vale uma vez, por 1 hora):"
    echo "${url%/}/redefinir-senha#$token"
    ;;
reports)
    n="${1:-20}"
    case "$n" in *[!0-9]* | '') echo "n deve ser um número" >&2; exit 2 ;; esac
    sql -P pager=off -v n="$n" <<'SQL'
SELECT r.id, r.created_at::timestamp(0) AS quando, u.display_name AS quem, r.page AS pagina,
       r.match_id AS partida, r.message AS relato
FROM reports r JOIN users u ON u.id = r.user_id
ORDER BY r.id DESC LIMIT :'n'::int;
SQL
    ;;
*)
    sed -n '2,13p' "$0" | sed 's/^# \{0,1\}//'
    exit 2
    ;;
esac
