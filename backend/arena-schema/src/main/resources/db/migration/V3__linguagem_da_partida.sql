-- ADR 0030: um desafio aceita várias linguagens, e cada partida usa uma. As partidas anteriores são
-- todas em Python, a única que existia.
ALTER TABLE matches ADD COLUMN language VARCHAR(20) NOT NULL DEFAULT 'python';
