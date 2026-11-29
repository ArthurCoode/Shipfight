-- Schema inicial (seção 13 da especificação, com as ADRs 0020 e 0023).
-- Regra: migração aplicada nunca é editada. Mudança = nova migração V2__..., V3__...

CREATE TABLE users (
  id            BIGSERIAL PRIMARY KEY,
  email         VARCHAR(255) NOT NULL UNIQUE,
  display_name  VARCHAR(60)  NOT NULL,
  password_hash VARCHAR(100) NOT NULL,          -- BCrypt
  created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE kits (
  id     VARCHAR(60)  PRIMARY KEY,              -- 'api-tarefas'
  title  VARCHAR(120) NOT NULL
);

CREATE TABLE kit_versions (
  id                 BIGSERIAL PRIMARY KEY,
  kit_id             VARCHAR(60)  NOT NULL REFERENCES kits(id),
  version            VARCHAR(20)  NOT NULL,
  hidden_tests_hash  CHAR(64)     NOT NULL,     -- sha256 de tests/hidden
  runtime_image      VARCHAR(200) NOT NULL,
  config_json        JSONB        NOT NULL,     -- kit.yaml convertido
  active             BOOLEAN      NOT NULL DEFAULT true,
  created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
  UNIQUE (kit_id, version)
);

CREATE TABLE matches (
  id              UUID PRIMARY KEY,
  kit_version_id  BIGINT      NOT NULL REFERENCES kit_versions(id),
  mode            VARCHAR(20) NOT NULL CHECK (mode IN ('SOLO_GHOST', 'DUEL')),
  tier            VARCHAR(10) NOT NULL CHECK (tier IN ('JUNIOR', 'PLENO', 'SENIOR')),
  state           VARCHAR(30) NOT NULL
                  CHECK (state IN ('CREATED', 'ROUND_ACTIVE', 'ROUND_EVALUATING', 'FINISHED', 'ABANDONED')),
  current_round   SMALLINT,
  ghost_run_id    BIGINT,                       -- FK adicionada depois de ghost_runs
  started_at      TIMESTAMPTZ,
  finished_at     TIMESTAMPTZ,
  version         INT         NOT NULL DEFAULT 0,   -- lock otimista (@Version)
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE match_players (
  match_id     UUID   NOT NULL REFERENCES matches(id),
  user_id      BIGINT NOT NULL REFERENCES users(id),
  final_score  NUMERIC(8,2),
  result       VARCHAR(10) CHECK (result IN ('WIN', 'LOSS', 'DRAW', 'ABANDONED')),
  PRIMARY KEY (match_id, user_id)
);
CREATE INDEX idx_match_players_user ON match_players(user_id);

CREATE TABLE match_rounds (
  match_id   UUID        NOT NULL REFERENCES matches(id),
  number     SMALLINT    NOT NULL,
  starts_at  TIMESTAMPTZ NOT NULL,
  ends_at    TIMESTAMPTZ NOT NULL,              -- prazo, definido pelo servidor
  PRIMARY KEY (match_id, number)
);

CREATE TABLE submissions (
  id            BIGSERIAL PRIMARY KEY,
  match_id      UUID        NOT NULL REFERENCES matches(id),
  user_id       BIGINT      NOT NULL REFERENCES users(id),
  round_number  SMALLINT    NOT NULL,
  status        VARCHAR(20) NOT NULL CHECK (status IN ('ACCEPTED', 'LATE', 'REJECTED')),
  reject_reason VARCHAR(100),
  sha256        CHAR(64)    NOT NULL,
  size_bytes    INT         NOT NULL,
  content       BYTEA       NOT NULL,           -- zip; no MVP fica no banco
  received_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_submissions_lookup ON submissions(match_id, user_id, round_number, received_at DESC);

CREATE TABLE evaluation_jobs (
  id             BIGSERIAL PRIMARY KEY,
  submission_id  BIGINT      NOT NULL UNIQUE REFERENCES submissions(id),
  status         VARCHAR(20) NOT NULL DEFAULT 'PENDING'
                 CHECK (status IN ('PENDING', 'RUNNING', 'DONE', 'FAILED', 'CANCELLED')),
  attempts       SMALLINT    NOT NULL DEFAULT 0,
  locked_by      VARCHAR(100),
  locked_at      TIMESTAMPTZ,
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
  finished_at    TIMESTAMPTZ
);
-- Índice parcial: a fila só olha os PENDING, e eles são poucos perto do histórico.
CREATE INDEX idx_jobs_pending ON evaluation_jobs(created_at) WHERE status = 'PENDING';
CREATE INDEX idx_jobs_running ON evaluation_jobs(locked_at) WHERE status = 'RUNNING';

CREATE TABLE evaluation_results (
  id                  BIGSERIAL PRIMARY KEY,
  job_id              BIGINT       NOT NULL UNIQUE REFERENCES evaluation_jobs(id),
  passed              INT          NOT NULL,
  total               INT          NOT NULL,
  score               NUMERIC(8,2) NOT NULL,    -- pontos da rodada, 2 casas (exibição)
  duration_ms         INT          NOT NULL,
  kit_version         VARCHAR(20)  NOT NULL,
  hidden_tests_hash   CHAR(64)     NOT NULL,
  runtime_image       VARCHAR(200) NOT NULL,
  harness_version     VARCHAR(20)  NOT NULL,
  submission_sha256   CHAR(64)     NOT NULL,
  stderr_excerpt      TEXT,                     -- até 64 KB; NUNCA enviado ao jogador (ADR 0023)
  created_at          TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE test_case_results (
  result_id    BIGINT       NOT NULL REFERENCES evaluation_results(id),
  position     SMALLINT     NOT NULL,           -- ordem de execução
  case_name    VARCHAR(100) NOT NULL,
  case_round   SMALLINT     NOT NULL,
  status       VARCHAR(20)  NOT NULL
               CHECK (status IN ('PASSED', 'FAILED', 'TIMEOUT', 'CRASHED', 'INVALID_OUTPUT', 'RUNNER_ABORTED')),
  duration_ms  INT          NOT NULL,
  PRIMARY KEY (result_id, case_name)
);

CREATE TABLE ghost_runs (
  id              BIGSERIAL PRIMARY KEY,
  kit_version_id  BIGINT       NOT NULL REFERENCES kit_versions(id),
  source_match_id UUID         REFERENCES matches(id),
  tier            VARCHAR(10)  NOT NULL CHECK (tier IN ('JUNIOR', 'PLENO', 'SENIOR')),
  display_name    VARCHAR(60)  NOT NULL,
  final_score     NUMERIC(8,2) NOT NULL,
  is_synthetic    BOOLEAN      NOT NULL DEFAULT false,
  events_json     JSONB        NOT NULL,        -- [{round, at_seconds, passed, total, score}]
  created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

ALTER TABLE matches ADD CONSTRAINT fk_matches_ghost_run FOREIGN KEY (ghost_run_id) REFERENCES ghost_runs(id);

-- Etapa 6
CREATE TABLE ratings (
  user_id      BIGINT       NOT NULL REFERENCES users(id),
  language     VARCHAR(20)  NOT NULL,
  tier         VARCHAR(10)  NOT NULL,
  rating       NUMERIC(8,2) NOT NULL DEFAULT 1500,
  deviation    NUMERIC(8,2) NOT NULL DEFAULT 350,
  volatility   NUMERIC(8,6) NOT NULL DEFAULT 0.06,
  games        INT          NOT NULL DEFAULT 0,
  updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, language, tier)
);
