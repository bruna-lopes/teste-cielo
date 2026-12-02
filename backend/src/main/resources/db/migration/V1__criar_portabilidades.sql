CREATE TABLE portabilidades (
    protocolo TEXT NOT NULL PRIMARY KEY,
    criada_em INTEGER NOT NULL,
    conclusao_prevista_em INTEGER NOT NULL,
    status_final TEXT NOT NULL CHECK (status_final IN ('CONFIRMADA', 'REJEITADA')),
    CHECK (conclusao_prevista_em >= criada_em)
) STRICT;
