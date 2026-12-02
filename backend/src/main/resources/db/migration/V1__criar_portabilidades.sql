CREATE TABLE portabilidades (
    protocolo UUID PRIMARY KEY,
    criada_em TIMESTAMP WITH TIME ZONE NOT NULL,
    conclusao_prevista_em TIMESTAMP WITH TIME ZONE NOT NULL,
    status_final VARCHAR(16) NOT NULL CHECK (status_final IN ('CONFIRMADA', 'REJEITADA')),
    CHECK (conclusao_prevista_em >= criada_em)
);
