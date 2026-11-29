# Imagem do programa do jogador (seção 11.1).
#
# Build:  docker build -t arena-sandbox-python:3.12 sandbox/python
#
# A base é fixada por DIGEST, não só pela tag: "3.12-slim" muda a cada patch do Python ou do
# Debian, e a seção 10.4 exige que a mesma submissão gere sempre o mesmo placar.
FROM python:3.12-slim@sha256:5b5fe805d367f8f5a359ded6ab2652b7f9a206453ee6ee789c0045ba6ec15016

# Sem pip, sem ensurepip: o jogador não instala dependências (seção 18).
# Usuário não-root 10001, sem home e sem shell de login.
RUN set -eux; \
    rm -rf /usr/local/bin/pip* \
           /usr/local/lib/python3.12/site-packages/pip \
           /usr/local/lib/python3.12/site-packages/pip-* \
           /usr/local/lib/python3.12/ensurepip; \
    groupadd --gid 10001 player; \
    useradd --uid 10001 --gid 10001 --no-create-home --home-dir /nonexistent --shell /usr/sbin/nologin player

# ADR 0016: stdout sem buffer, sem __pycache__, hash determinístico, UTF-8.
ENV PYTHONUNBUFFERED=1 \
    PYTHONDONTWRITEBYTECODE=1 \
    PYTHONHASHSEED=0 \
    PYTHONUTF8=1

# Os arquivos do jogador entram por bind mount SOMENTE LEITURA em /app.
WORKDIR /app
USER 10001:10001
CMD ["python", "-u", "main.py"]
