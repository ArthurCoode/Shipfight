# JavaScript e TypeScript (ADR 0030). O Node 24 executa .ts direto, sem compilador e sem dependências.
# Build: docker build -t arena-sandbox-node:24 sandbox/node
FROM node:24-alpine@sha256:da569d43a16b0fb87cfd57abdbf55e8bf7175a19683ebca4328bbddb68061a4c
RUN set -eux; rm -rf /usr/local/lib/node_modules /usr/local/bin/npm /usr/local/bin/npx /usr/local/bin/corepack /usr/local/bin/yarn* /opt/yarn*; addgroup -g 10001 player; adduser -D -H -u 10001 -G player -s /sbin/nologin player
WORKDIR /app
USER 10001:10001
