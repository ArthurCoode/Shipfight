# PHP (ADR 0030).
# Build: docker build -t arena-sandbox-php:8.4 sandbox/php
FROM php:8.4-cli-alpine@sha256:d64c04fbee7a93c48226fe40380b5e121856d90739dadb7c74574f9995338700
RUN set -eux; rm -f /usr/local/bin/pecl /usr/local/bin/pear /usr/local/bin/phpize /usr/local/bin/docker-php-*; addgroup -g 10001 player; adduser -D -H -u 10001 -G player -s /sbin/nologin player
ENTRYPOINT []
WORKDIR /app
USER 10001:10001
