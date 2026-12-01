# 0029 — Endurecimento (Etapa 7) e nome Shipfight

- **Status:** aceita (01/12/2026)
- **Data:** 01/12/2026
- **Afeta:** ESPEC seções 11, 14, 16 (Etapa 7)

## Contexto

A API vai ser exposta à internet. A revisão da seção 11 encontrou falhas reais no que já estava pronto, e o produto ganhou nome definitivo.

**Exceção de processo:** o piloto (Etapa 0) e o GIF (Etapa 4) continuam pendentes. Seguir com o código da Etapa 7 foi decisão do dono do projeto, estendendo a exceção da ADR 0028.

## Decisão

### Nome
O produto é **Shipfight**. `arena` continua como codinome interno (pacotes Java, módulos, `ARENA_*`, métricas, imagens, `ESPEC-ARENA.md`). Renomear tudo quebraria configurações e painéis sem benefício para quem joga.

### Sandbox: falhas encontradas e corrigidas
| Falha | Correção |
|---|---|
| `/dev/shm` era gravável, contra a regra "só /tmp" | `--ipc=none` |
| O Docker gravava em disco todo o stdout/stderr hostil (confirmado com 20 MB) | `--log-driver=none`; o harness lê pelo attach |
| Imagem ausente seria buscada no Docker Hub, com um nome que não é nosso | `--pull=never` |
| O id padrão do worker inclui o PID: reiniciado, ele não reconhecia os containers órfãos | `ARENA_WORKER_ID` fixo no systemd e aviso no log |

### API
- **Requisições:** token bucket em memória, 30/min por usuário e 60/min por IP sem login. Submissão (15/min) e SSE (30/min) têm cota própria, para que atualizar a tela não impeça uma submissão no último segundo.
- **Login:** limites de falha a cada 15 min por conta+IP (5), IP (20) e conta (50). A ficha é gasta antes de conferir a senha. Cadastro: 10/h por IP.
- **IP:** sempre de `getRemoteAddr()`. Em produção o Tomcat interpreta o header só vindo do proxy, e o Caddy descarta o que o cliente mandou. IPv6 conta por /64.
- **Tetos:** 10 streams SSE, 3 salas abertas e 3 partidas em andamento por usuário; salas expiram em 1 h; submissões atrasadas gravam no máximo 10 por rodada (antes, sem limite).
- **Logout** encerra os streams SSE do usuário.
- **Senha:** limite de 72 **bytes**. Antes, uma senha longa com acentos dava erro 500.
- **Headers:** CSP restritivo na API e outro no frontend, `no-referrer` (o link de convite é uma credencial), HSTS no proxy.
- **Porta de gestão** 8082 separada: métricas e health não existem na porta da API.
- **Auditoria** no logger `arena.audit`: só ids, códigos e IP. Nunca e-mail, senha, convite ou texto do usuário.
- **Autorização:** o teste lê as rotas do próprio Spring. Um endpoint novo não classificado reprova o build.

### Produção
Caddy (HTTPS, frontend e proxy) + API + PostgreSQL em Compose, e worker em systemd. Ver `deploy/`.

## Alternativas consideradas

- **Redis ou Bucket4j para os limites:** mais infraestrutura para uma instância só.
- **Trancar a conta após N erros:** permite trancar a conta dos outros.
- **Auditoria em tabela:** o log já sai do container e não cresce no banco.

## Consequências

- Reiniciar a API zera os limites. Aceitável com uma instância.
- **Cadastro revela se um e-mail existe** (409 `EMAIL_TAKEN`). Evitar isso exige confirmação por e-mail, fora do escopo; o limite por IP reduz a enumeração.
- Não há recuperação de senha nem verificação de e-mail.
- API e worker usam o mesmo usuário do banco.
