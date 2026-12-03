DROP INDEX solicitacoes_proxima_consulta;
DROP INDEX solicitacoes_proximo_envio;

ALTER TABLE solicitacoes_portabilidade RENAME COLUMN status TO status_anterior;
ALTER TABLE solicitacoes_portabilidade ADD COLUMN status TEXT NOT NULL DEFAULT 'ENVIANDO'
    CHECK (status IN ('ENVIANDO', 'PENDENTE', 'EM_RECONCILIACAO', 'CONFIRMADA', 'REJEITADA'));
UPDATE solicitacoes_portabilidade SET status = status_anterior;
ALTER TABLE solicitacoes_portabilidade DROP COLUMN status_anterior;

ALTER TABLE solicitacoes_portabilidade ADD COLUMN protocolo_recebido_em INTEGER;
UPDATE solicitacoes_portabilidade AS s
SET protocolo_recebido_em = COALESCE((
    SELECT MIN(e.ocorrido_em) FROM eventos_portabilidade e
    WHERE e.chave_idempotencia = s.chave_idempotencia
      AND e.tipo IN ('PROTOCOLO_RECEBIDO', 'ACOMPANHAMENTO_INICIADO')
), unixepoch() * 1000)
WHERE s.status = 'PENDENTE';

CREATE INDEX solicitacoes_proxima_consulta ON solicitacoes_portabilidade (proxima_consulta_em)
    WHERE status IN ('PENDENTE', 'EM_RECONCILIACAO');

CREATE INDEX solicitacoes_proximo_envio ON solicitacoes_portabilidade (proximo_envio_em)
    WHERE status = 'ENVIANDO';
