# 0027 — Código aberto, kits de treino e kits competitivos

- **Status:** aceita (01/12/2026)
- **Data:** 01/12/2026
- **Afeta:** ESPEC seções 7, 11.5, 16, 19

## Contexto

O projeto será aberto a outros devs e o repositório é público. Ele contém `kits/api-tarefas/tests/hidden/` e `reference/`, o que contradiz a regra "os testes ocultos nunca saem do servidor". Apagar os arquivos não resolve: eles continuam no histórico e nos clones.

## Decisão

- **A plataforma é aberta, sob Apache-2.0.** A segurança do sandbox não depende de segredo.
- **Kit de treino:** público por inteiro, sem efeito no rating. É o caso do `api-tarefas`, que também serve de exemplo e de base para o CI.
- **Kit competitivo:** vive num repositório privado. A regra "nunca sai do servidor" passa a valer para ele. Precisa ser um **desafio novo**: trocar só os casos do `api-tarefas` não adianta, porque a `reference/` pública continua resolvendo tudo.
- O tipo é declarado no `kit.yaml` e aplicado no servidor (Etapa 6). **O padrão é treino**: esquecer o campo nunca torna competitivo um kit público.
- Os kits entram por `ARENA_KITS_DIR`, na API e no worker.
- Kits competitivos são **rotacionados**. O nome dos casos é visível e o conteúdo pode ser deduzido aos poucos; um kit aposentado pode virar treino.
- O CI roda com `permissions: contents: read` e só em runners do GitHub. Um self-hosted runner executaria código de desconhecidos vindos de forks.

## Alternativas consideradas

- **Repositório privado até o beta:** esconde o portfólio e só adia o problema.
- **Reescrever o histórico:** não alcança clones e caches.
- **Criptografar os testes no repositório:** a chave vira o novo segredo e o CI de forks não funcionaria.
- **AGPL-3.0:** obrigaria quem hospeda versões modificadas a publicar as mudanças. A Apache-2.0 foi preferida por ser mais simples de adotar.

## Consequências

- Qualquer pessoa roda, estuda e testa a plataforma inteira com um kit real.
- Não há kit competitivo até que o primeiro seja criado no repositório privado.
- O piloto (Etapa 0) pode usar o `api-tarefas`, avisando que é treino.
- Abrir o código não é abrir a instância: estranhos só executam código num servidor nosso depois da revisão da Etapa 7.
