-- Envio por repositório Git (ADR 0032): de onde veio o código e o commit exato avaliado.
-- NULL nos envios por .zip.
ALTER TABLE submissions
  ADD COLUMN source_repo   VARCHAR(300),
  ADD COLUMN source_commit CHAR(40);
