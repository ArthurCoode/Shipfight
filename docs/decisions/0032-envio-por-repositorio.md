# 0032 — Envio por repositório Git

- **Status:** aceita (01/12/2026)
- **Data:** 01/12/2026
- **Afeta:** ESPEC seções 9, 10 e 14; ADR 0031

## Contexto

Enviar um .zip a cada tentativa atrapalha quem trabalha com Git: é preciso compactar, achar o arquivo e arrastar, e um zip errado vira uma tentativa perdida. O dono do projeto pediu o link do repositório como forma principal de envio, com o .zip como segunda opção, e que o jogador prepare o repositório antes de a partida começar.

O risco é o servidor buscar algo na internet a pedido do jogador. Mal feito, isso vira SSRF: o jogador apontaria o servidor para a rede interna ou para o endereço de metadados da nuvem.

## Decisão

### O que é aceito
Só repositórios **públicos** do GitHub e do GitLab, por link `https`. Também valem `.git` no fim, `/tree/ramo` e subgrupos do GitLab. Sem ramo no link, vale o ramo principal (`HEAD`).

### Como o código é buscado
- **Do link saem só o caminho e o ramo.** O `RepoRef` valida cada parte por expressão regular. O servidor nunca acessa o endereço digitado: monta os endereços sobre hosts fixos (`github.com`, `codeload.github.com` e `gitlab.com`).
- **Commit fixado em dois passos.** Primeiro o servidor descobre o commit atual do ramo:
  - no GitHub, lendo o hash no redirecionamento de `archive/HEAD.zip`, sem seguir o redirecionamento;
  - no GitLab, pela API pública.

  Depois baixa o zip **daquele commit**. O commit avaliado fica gravado em `submissions.source_commit`.
- **Tetos:** 5 MB no download, 1 MB por arquivo e 2 MB de código no total. A leitura para ao passar do teto.
- **Só o código vai para a avaliação.** Fica só o código da linguagem da partida, sem pastas ocultas (`.git`, `.github`, `.venv`), `node_modules` e `__pycache__`; README, imagens e licença ficam de fora. O resultado passa pelo `SubmissionExtractor`, com as mesmas regras do .zip.
- **Limite próprio:** 12 buscas por minuto e por jogador, além do limite de envios.

### Prazo
Vale o instante em que o pedido chegou ao servidor, não o fim do download, que pode levar alguns segundos. Assim a rede do GitHub não tira o ponto de ninguém. Na prática, um push feito nesses segundos ainda pode entrar.

### Antes da partida
O saguão mostra quatro passos:
1. baixar o starter;
2. criar o repositório, com um botão para `github.com/new` já preenchido com nome, descrição e visibilidade pública;
3. comandos `git` prontos para copiar;
4. um campo para colar o link e **verificar**, que confere se o repositório existe, é público e tem o arquivo principal na raiz.

O nome sugerido tem um sufixo aleatório. O link fica guardado no navegador, por partida.

### Durante a partida
"Repositório" é a aba padrão do painel de envio. Os botões "Testar o último commit" e "Enviar o último commit" usam o mesmo caminho do .zip, e a lista de envios mostra o commit de cada um.

## Alternativas consideradas

- **`git clone` no servidor:** traria o protocolo Git inteiro (submódulos, LFS e ganchos de configuração) para dentro da API. O zip do commit é só um arquivo, e já sabemos validar zips.
- **Repositórios privados, via GitHub App ou token do jogador:** guardar credenciais de terceiros e lidar com permissões. Fica para quando houver desafio competitivo.
- **Qualquer host Git:** cada host tem outro formato de arquivo e outros riscos. Os hosts fixos são o que impede o SSRF.
- **Webhook a cada push:** exige configurar o repositório e expõe um endpoint público. O clique é explícito e conta como tentativa, como no .zip.

## Consequências

- O repositório precisa ser **público** durante a partida. O adversário não recebe o link, e o nome sugerido não é adivinhável, mas o código fica visível para quem tiver o link. Nos desafios diários, que não valem rating, o risco é aceitável. Para partidas com rating, este ADR precisa ser revisto.
- A API passa a sair para a internet. Em produção, o firewall precisa permitir HTTPS de saída para os dois hosts.
- Se o GitHub ou o GitLab estiverem fora do ar, o envio por repositório falha com `REPO_UNAVAILABLE`, e o .zip continua funcionando.
- O GitLab recusa o endereço de download da página (`/-/archive`) a clientes automáticos, com 403. Por isso o download usa a API documentada, `repository/archive.zip?sha=`.
- `HttpRepoFetcherNetworkTest` testa os dois hosts de verdade, mas só com `ARENA_NETWORK_TESTS=true`: o CI não depende da internet.
