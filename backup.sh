#!/usr/bin/env bash
# PostgreSQL backup on the VPS: root cron at 03:00 and before every deploy. Keeps 14 days.
set -euo pipefail
BACKUP_DIR=/root/backups
mkdir -p "$BACKUP_DIR"
cd /opt/fluiar
file="$BACKUP_DIR/selecao-$(date +%F-%H%M).sql.gz"
docker compose -f compose.prod.yaml exec -T db pg_dump --clean --if-exists -U selecao -d selecao | gzip > "$file.tmp"
mv "$file.tmp" "$file"
find "$BACKUP_DIR" -name 'selecao-*.sql.gz' -mtime +14 -delete
