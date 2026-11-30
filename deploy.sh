#!/usr/bin/env bash
# Updates production. The images are built here because the VPS network drops large downloads.
# They are uploaded in 20 MB parts, so a dropped connection only resends the unfinished part.
# Needs Docker running here.
set -euo pipefail
cd "$(dirname "$0")"
HOST=root@177.153.70.108
PARTS="${TMPDIR:-/tmp}/fluiar-image-parts"
VECTOR_IMAGE=timberio/vector:0.62.0-alpine   # must match the vector image in compose.prod.yaml

docker build --platform linux/amd64 -t fluiar-api ./api
# Same API origin as the web build arg in compose.prod.yaml.
docker build --platform linux/amd64 -t fluiar-web --build-arg NEXT_PUBLIC_API_URL=http://api:8080 ./ui/nextjs
rm -rf "$PARTS" && mkdir -p "$PARTS"
docker pull --platform linux/amd64 "$VECTOR_IMAGE"   # the VPS cannot download it, so it ships with our images
docker save --platform linux/amd64 fluiar-api fluiar-web "$VECTOR_IMAGE" | gzip | split -b 20m - "$PARTS/part-"

# .env is excluded so --delete never removes the server's secrets.
until rsync -a --delete --timeout=30 \
  --exclude .git --exclude .env --exclude '.env.*' --exclude node_modules --exclude .next --exclude target \
  --exclude .superpowers --exclude .worktrees --exclude .idea --exclude .opencode --exclude .playwright-mcp \
  --exclude .DS_Store \
  ./ "$HOST":/opt/fluiar/; do echo "Connection dropped, retrying..."; sleep 5; done
until rsync -a --delete --timeout=30 "$PARTS/" "$HOST":/root/fluiar-image-parts/; do echo "Connection dropped, resuming..."; sleep 5; done
# Backup right before the new images replace the running ones (the restore point for a failed migration).
ssh -o ServerAliveInterval=15 "$HOST" '/opt/fluiar/backup.sh && cat /root/fluiar-image-parts/part-* | gunzip | docker load && cd /opt/fluiar && docker compose -f compose.prod.yaml up -d && docker image prune -f'
