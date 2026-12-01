-- Etapa 6: duelo 1v1 por convite e rating (ADR 0028).

-- ranked é COPIADO do kit na criação: mudar o kit depois não muda o que valia na partida.
ALTER TABLE matches
  ADD COLUMN invite_code VARCHAR(32) UNIQUE,
  ADD COLUMN host_id     BIGINT REFERENCES users(id),   -- quem criou a sala
  ADD COLUMN ranked      BOOLEAN NOT NULL DEFAULT false,
  ADD CONSTRAINT chk_matches_invite CHECK ((mode = 'DUEL') = (invite_code IS NOT NULL AND host_id IS NOT NULL)),
  ADD CONSTRAINT chk_matches_ranked CHECK (mode = 'DUEL' OR NOT ranked);

ALTER TABLE match_players ADD COLUMN ready_at TIMESTAMPTZ;

-- Uma linha por jogador e partida: a PK impede aplicar o rating duas vezes, e o histórico explica
-- a nota atual.
CREATE TABLE rating_changes (
  match_id          UUID         NOT NULL,
  user_id           BIGINT       NOT NULL,
  rating_before     NUMERIC(8,2) NOT NULL,
  rating_after      NUMERIC(8,2) NOT NULL,
  deviation_before  NUMERIC(8,2) NOT NULL,
  deviation_after   NUMERIC(8,2) NOT NULL,
  volatility_before NUMERIC(8,6) NOT NULL,
  volatility_after  NUMERIC(8,6) NOT NULL,
  created_at        TIMESTAMPTZ  NOT NULL,
  PRIMARY KEY (match_id, user_id),
  FOREIGN KEY (match_id, user_id) REFERENCES match_players(match_id, user_id)
);
