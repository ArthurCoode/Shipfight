# Fase A: piloto assistido

> **Pergunta:** um dev que nunca viu o Shipfight consegue jogar **sem ajuda** e entende o enunciado gerado?
> **Formato:** 4 a 6 pessoas de confiança, uma chamada de vídeo de 1h15, a plataforma rodando na máquina do organizador.
> **Passa quando:** 4 de 5 enviam a primeira solução própria sem ajuda ([`beta.md`](beta.md)).

O roteiro anterior, com `tools/arena_local.py` e arquivos mandados à mão, foi substituído: agora os convidados jogam na própria plataforma.

## Riscos desta fase

- **Sem gVisor.** No Windows, o código dos convidados roda no Docker comum: o isolamento é mais fraco que o de produção. Por isso a fase A é só com pessoas de confiança.
- **Sua máquina fica acessível.** Com um túnel, ela fica acessível pela internet durante a sessão. O cadastro fica fechado por convite, e o túnel cai no fim da chamada.
- **Nada daqui vai para produção.** As contas e partidas do piloto ficam no banco da sua máquina.

## Preparação (no dia anterior)

1. Suba a plataforma com cadastro por convite:

   ```bash
   # API e banco (portas da sua máquina: 18080 e 15432)
   ARENA_INVITE_ONLY=true ARENA_DB_PORT=15432 ARENA_API_PORT=18080 docker compose up -d --build postgres api
   # Worker, que também roda o bot dos desafios diários
   (cd backend && ./mvnw -q -DskipTests package -pl arena-worker -am)
   set -a; . ./.env; set +a
   ARENA_ALLOW_INSECURE_RUNTIME=true ARENA_WORKER_ID=piloto ARENA_WORKER_METRICS_PORT=18081 \
     ARENA_DB_URL=jdbc:postgresql://localhost:15432/arena ARENA_KITS_DIR=kits ARENA_DAILY_DIR=daily \
     java -jar backend/arena-worker/target/arena-worker.jar
   # Frontend (outra janela)
   cd frontend && VITE_API_TARGET=http://127.0.0.1:18080 VITE_ALLOWED_HOSTS=.trycloudflare.com npx vite --port 5180 --host
   ```

2. Crie um convite por pessoa e mande por mensagem direta:

   ```bash
   SHIPFIGHT_PSQL="docker compose exec -T postgres psql -U arena -d arena" sh deploy/admin.sh invite "Nome da pessoa" 2
   ```

3. Jogue uma partida inteira você mesmo, num desafio de hoje, para confirmar que o worker avalia.
4. Na hora da chamada, dê acesso:
   - **Presencial ou mesma rede:** `http://<ip-da-sua-máquina>:5180`.
   - **Remoto:** um túnel temporário para a porta 5180 (por exemplo `cloudflared tunnel --url http://localhost:5180`). Desligue ao final.

## Roteiro da sessão

| Tempo | O quê | Você observa |
|---|---|---|
| 0:00 | Boas-vindas. Diga só: "entre no link, use o convite e jogue um desafio do dia". **Não explique a tela.** | Onde cada pessoa trava sozinha |
| 0:05 | Cadastro, escolha de faixa e linguagem, starter e repositório | Conseguem criar o repositório e verificar o link sozinhos? Quem prefere o .zip? |
| 0:10 | **Rodada 1.** Leem o enunciado e implementam | Usam "Testar" antes de "Enviar"? Entendem o diagnóstico? |
| 0:30 | Rodadas 2 e 3, com "Concluir rodada" quando terminarem | Percebem que a rodada nova continua sobre o mesmo código? |
| 1:00 | Resultado e as perguntas abaixo | |

Regra para o organizador: **só ajude quando alguém pedir**, e anote o pedido. Cada ajuda é um defeito da tela ou do enunciado.

Durante a sessão, `sh deploy/admin.sh reports` (com o mesmo `SHIPFIGHT_PSQL`) mostra o que mandaram pelo "Relatar problema".

## Perguntas ao final

1. Em que momento você não soube o que fazer?
2. Algum enunciado foi ambíguo? Qual regra?
3. "Testar" mostrou o suficiente para achar o erro?
4. Enviar pelo repositório foi mais fácil que pelo .zip?
5. A dificuldade bateu com a faixa que você escolheu?
6. O tempo das rodadas foi curto, bom ou longo?
7. De 1 a 5, o resultado pareceu justo? Por quê?
8. Voltaria amanhã? O que faria você voltar?

## Registro

### Sessão 1 — dd/mm/aaaa

| Convidado | Faixa | Linguagem | Enviou sem ajuda | Usou "Testar" | R1 | R2 | R3 | Justo (1–5) | Voltaria |
|---|---|---|---|---|---|---|---|---|---|
| | | | | | | | | | |

**Pedidos de ajuda (o quê e em que tela):**

**Regras de enunciado apontadas como ambíguas (desafio e regra):**

**Problemas técnicos:**

### Conclusão

- Enviaram a primeira solução sem ajuda: _ de _ (meta: 4 de 5).
- **Decisão:** seguir para a fase B? O que muda antes?
