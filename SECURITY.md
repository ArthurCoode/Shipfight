# Política de segurança

O Shipfight executa código hostil por definição. Relatos de falha são muito bem-vindos.

## Como relatar

**Não abra issue pública.** Use *Security → Report a vulnerability* neste repositório (Private Vulnerability Reporting do GitHub). Inclua o que conseguiu fazer, os passos para reproduzir, o commit e o runtime (gVisor ou `runc`).

Este é um projeto mantido por uma pessoa: não há prazo garantido nem recompensa. Combine a divulgação antes de publicar detalhes.

## O que interessa

- Escapar do sandbox, acessar a rede, o host ou arquivos de outro job.
- Ler testes ocultos de um kit **competitivo** pela plataforma, ou dados de outro jogador.
- Alterar um placar, um rating ou o prazo de uma rodada.
- Contornar autenticação, sessão ou CSRF.

## O que já é conhecido

- Os testes ocultos e a solução do kit `api-tarefas` são públicos de propósito: ele é de treino (ADR 0027).
- `ARENA_ALLOW_INSECURE_RUNTIME=true` desliga a exigência do gVisor. É só para desenvolvimento.
- O acesso do worker ao Docker equivale a root no host (ADR 0017).
- As senhas do `docker-compose.yml` são locais; as portas ficam presas em `127.0.0.1`.

Pesquise na **sua** instalação local. Não ataque instâncias hospedadas por outras pessoas.
