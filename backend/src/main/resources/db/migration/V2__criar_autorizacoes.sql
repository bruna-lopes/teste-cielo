CREATE TABLE autorizacoes (
    id TEXT NOT NULL PRIMARY KEY,
    beneficiario_id TEXT NOT NULL,
    convenio_id TEXT NOT NULL,
    UNIQUE (beneficiario_id, convenio_id)
) STRICT;
