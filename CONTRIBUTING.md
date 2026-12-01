# Como contribuir

Obrigado pelo interesse! Antes de começar, leia a [`ESPEC-ARENA.md`](ESPEC-ARENA.md): ela é a referência do projeto, e a seção 18 lista o que está **fora do escopo**. Para mudanças grandes, abra uma issue antes do código.

## Ambiente

JDK 21+, Python 3.12+, Node 24 e Docker. O Maven vem pelo wrapper.

```bash
docker build -t arena-sandbox-python:3.12 sandbox/python
cd backend && ./mvnw verify            # Windows: .\mvnw.cmd verify
cd ../frontend && npm ci && npm test && npm run build
cd .. && python tools/arena_local.py validate --kit kits/api-tarefas   # precisa de pyyaml
```

Sem gVisor (Windows/macOS), defina `ARENA_ALLOW_INSECURE_RUNTIME=true` para rodar os testes do sandbox. O CI roda os mesmos testes com gVisor, e ele é a palavra final.

## Regras

- **Determinismo:** a mesma submissão gera sempre o mesmo placar. Nada de `double` na pontuação.
- **Segurança:** código de jogador só roda no sandbox. As flags de isolamento não são configuráveis (ADR 0022).
- **Testes são obrigatórios** para pontuação, transição de estado, autorização e limites do sandbox.
- **Decisão técnica vira ADR** em `docs/decisions/`, com Contexto, Decisão, Alternativas e Consequências.
- **Migração do Flyway aplicada nunca é editada:** crie a próxima `V<N>__`.
- Commits pequenos, em português: `feat(runner): limita a memória do container`.

## Kits

Um kit é só uma pasta de arquivos (seção 7 da spec). Há dois tipos (ADR 0027):

- **Treino:** público, testes inclusive. Pode ser proposto por pull request.
- **Competitivo:** vale rating, então os testes ocultos e a referência são secretos. **Nunca envie um kit competitivo para este repositório**, nem em branch, fork ou issue: o que foi publicado uma vez deixa de ser secreto.

Para usar kits de fora do repositório, aponte `ARENA_KITS_DIR` para a pasta deles, na API e no worker.

## Licença

Ao contribuir, você concorda em licenciar a contribuição sob a [Apache-2.0](LICENSE). Vulnerabilidades: veja o [`SECURITY.md`](SECURITY.md).
