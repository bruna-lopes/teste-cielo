ALTER TABLE solicitacoes_portabilidade ADD COLUMN registrada_em INTEGER NOT NULL DEFAULT 0;

UPDATE solicitacoes_portabilidade AS s
SET registrada_em = COALESCE((
    SELECT MIN(e.ocorrido_em) FROM eventos_portabilidade e
    WHERE e.chave_idempotencia = s.chave_idempotencia AND e.tipo = 'SOLICITADA'
), unixepoch() * 1000);

DROP INDEX solicitacoes_proximo_envio;
CREATE INDEX solicitacoes_proximo_envio ON solicitacoes_portabilidade (protocolo, proximo_envio_em)
    WHERE protocolo IS NULL AND status IN ('ENVIANDO', 'EM_RECONCILIACAO');

CREATE INDEX solicitacoes_prazo_envio ON solicitacoes_portabilidade (protocolo, registrada_em)
    WHERE protocolo IS NULL AND status = 'ENVIANDO';
