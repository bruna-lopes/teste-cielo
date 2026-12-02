ALTER TABLE portabilidades ADD COLUMN chave_idempotencia TEXT;
ALTER TABLE portabilidades ADD COLUMN hash_solicitacao TEXT;
CREATE UNIQUE INDEX portabilidades_chave_idempotencia ON portabilidades (chave_idempotencia);

CREATE TABLE solicitacoes_portabilidade (
    chave_idempotencia TEXT NOT NULL PRIMARY KEY,
    hash_solicitacao TEXT NOT NULL,
    solicitacao_json TEXT NOT NULL,
    protocolo TEXT UNIQUE
) STRICT;
