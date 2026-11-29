# 0018 — Permissões do diretório do job, estrutura do zip e robustez do runner

- **Status:** aceita (29/11/2026). A seção "Permissões" foi **substituída pela ADR 0022** (base 0700, sem grupo).
- **Data:** 29/11/2026
- **Afeta:** ESPEC seções 8.3, 11.2, 11.3, 11.4

## Contexto

1. **Permissões.** A v1.0 mandava criar `/tmp/arena/<job_id>` com "permissões restritas", mas o processo do sandbox roda como `uid 10001` e precisa ler os arquivos. Com `0700` do usuário do worker, o jogador não conseguiria abrir nem o próprio `main.py`.
2. **Estrutura do zip.** Muita gente compacta a *pasta* do projeto, e o `main.py` chega como `minha-solucao/main.py`.
3. **Pipes no Java.** Se o stderr do processo não for drenado, o buffer do pipe (cerca de 64 KB) enche e o programa do jogador trava, gerando um `TIMEOUT` falso. Já o `BufferedReader.readLine()` não tem limite: os 100 MB do teste de ataque viram 100 MB na memória do worker.
4. **Containers órfãos.** `--rm` só age quando o container termina. Se o worker cair, o container pode continuar vivo.

## Decisão

### Permissões
- No host existe o grupo de sistema `arena-sandbox` com **gid 10001**, e o usuário `arena-worker` é membro dele.
- Diretório do job: dono `arena-worker:arena-sandbox`, modo `0750`. Arquivos: `0640`. O nome do diretório é o id do job.
- No container, o processo roda como `10001:10001`. O gid bate, então ele consegue ler, mas não gravar (o mount também é `:ro`).
- No modo inseguro do Windows, as permissões POSIX não se aplicam. Isso é aceito porque ali só roda código de teste.

### Estrutura do zip
- É obrigatório existir `main.py` na raiz **ou** dentro de uma única pasta raiz comum a todas as entradas. Nesse segundo caso, o worker remove esse prefixo.
- Entradas de diretório são ignoradas. Nomes com `\` são rejeitados com motivo explícito (`INVALID_PATH`).
- Os limites de arquivos e extensões valem depois da normalização.

### Leitura do processo
- O stderr é drenado numa **thread dedicada**. Ela guarda os primeiros 64 KB e descarta o resto.
- O stdout é lido por um **leitor de linha limitado**, que lê bytes até `\n`. Se passar de `max_output_bytes`, o caso vira `INVALID_OUTPUT` e o container é destruído.

### Containers órfãos
- Todo sandbox recebe `--label arena.job=<job_id>` e `--label arena.worker=<worker_id>`.
- Na inicialização, o worker remove os containers com a própria label `arena.worker` (`docker ps -aq --filter label=arena.worker=<id>` seguido de `docker rm -f`).

### Flags geradas pelo kit
- `--memory`, `--cpus`, `--pids-limit` e os timeouts saem do `kit.yaml`, não de constantes no código. As flags de isolamento (`--network=none`, `--read-only`, `--cap-drop=ALL` etc.) continuam fixas e **não são configuráveis pelo kit**.

## Alternativas consideradas

- **Diretório `0755` dentro de um pai `0711` com nome imprevisível.** É mais simples, mas qualquer usuário do host que descobrir o nome consegue ler.
- **Copiar os arquivos com `docker cp` em vez de bind mount.** Evita o problema de permissão, mas exige um container gravável antes do start.

## Consequências

- O setup do host (grupo, usuário) entra no README e no checklist da Etapa 7.
- O teste de ataque de 100 MB passa a verificar também a memória do worker.
