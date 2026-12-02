# Java (ADR 0030). Roda do código-fonte, em memória: nada é gravado no disco.
# Build: docker build -t arena-sandbox-java:25 sandbox/java
FROM eclipse-temurin:25-jdk@sha256:ce2ef9d2d67a68de5e196d4de9d743327c44a10b57fe02ec39f572c652cacfd3
RUN set -eux; groupadd --gid 10001 player; useradd --uid 10001 --gid 10001 --no-create-home --home-dir /nonexistent --shell /usr/sbin/nologin player
WORKDIR /app
USER 10001:10001
