ALTER TABLE solicitacoes_portabilidade ADD COLUMN proximo_envio_em INTEGER;
ALTER TABLE solicitacoes_portabilidade ADD COLUMN tentativas_envio INTEGER NOT NULL DEFAULT 0;

UPDATE solicitacoes_portabilidade SET proximo_envio_em = 0 WHERE status = 'ENVIANDO';

CREATE INDEX solicitacoes_proximo_envio ON solicitacoes_portabilidade (proximo_envio_em)
    WHERE status = 'ENVIANDO';

CREATE INDEX solicitacoes_beneficiario
    ON solicitacoes_portabilidade (json_extract(solicitacao_json, '$.beneficiarioId'));
