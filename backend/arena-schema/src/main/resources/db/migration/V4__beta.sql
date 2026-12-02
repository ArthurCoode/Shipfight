-- Fase A e B do beta (ADR 0031).

-- Teste com os casos PÚBLICOS antes de enviar (seção 10.3). Não pontua e não conta nas 10 tentativas.
ALTER TABLE submissions DROP CONSTRAINT submissions_status_check;
ALTER TABLE submissions ADD CONSTRAINT submissions_status_check
  CHECK (status IN ('ACCEPTED', 'LATE', 'REJECTED', 'PRACTICE'));

-- Envios que valem ponto passam na frente dos testes de prática.
ALTER TABLE evaluation_jobs ADD COLUMN priority SMALLINT NOT NULL DEFAULT 0;
DROP INDEX idx_jobs_pending;
CREATE INDEX idx_jobs_pending ON evaluation_jobs(priority, created_at) WHERE status = 'PENDING';

-- Enviado/esperado/recebido: SÓ para casos públicos. Nunca preenchido num caso oculto (ADR 0023).
ALTER TABLE test_case_results ADD COLUMN detail TEXT;

-- O jogador concluiu a rodada antes do prazo.
ALTER TABLE match_players ADD COLUMN finished_round SMALLINT;

-- Sessões antigas deixam de valer quando a senha muda ou a conta é excluída.
ALTER TABLE users
  ADD COLUMN session_version INT NOT NULL DEFAULT 0,
  ADD COLUMN deleted_at TIMESTAMPTZ;

-- Convite de uso único. Guarda-se só o hash: quem lê o banco não consegue usar um convite.
CREATE TABLE invites (
  code_hash  CHAR(64)     PRIMARY KEY,
  note       VARCHAR(100),
  created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
  expires_at TIMESTAMPTZ  NOT NULL,
  used_by    BIGINT       REFERENCES users(id),
  used_at    TIMESTAMPTZ
);

CREATE TABLE password_resets (
  token_hash CHAR(64)    PRIMARY KEY,
  user_id    BIGINT      NOT NULL REFERENCES users(id),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  expires_at TIMESTAMPTZ NOT NULL,
  used_at    TIMESTAMPTZ
);

CREATE TABLE reports (
  id         BIGSERIAL     PRIMARY KEY,
  user_id    BIGINT        NOT NULL REFERENCES users(id),
  match_id   UUID          REFERENCES matches(id),
  page       VARCHAR(200)  NOT NULL,
  message    VARCHAR(2000) NOT NULL,
  created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
