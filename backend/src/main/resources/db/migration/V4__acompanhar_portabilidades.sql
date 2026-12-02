ALTER TABLE solicitacoes_portabilidade ADD COLUMN status TEXT NOT NULL DEFAULT 'ENVIANDO'
    CHECK (status IN ('ENVIANDO', 'PENDENTE', 'CONFIRMADA', 'REJEITADA'));
ALTER TABLE solicitacoes_portabilidade ADD COLUMN proxima_consulta_em INTEGER;
ALTER TABLE solicitacoes_portabilidade ADD COLUMN tentativas INTEGER NOT NULL DEFAULT 0;
ALTER TABLE solicitacoes_portabilidade ADD COLUMN motivo_rejeicao TEXT;

UPDATE solicitacoes_portabilidade
SET status = 'PENDENTE', proxima_consulta_em = 0
WHERE protocolo IS NOT NULL;

CREATE INDEX solicitacoes_proxima_consulta ON solicitacoes_portabilidade (proxima_consulta_em)
    WHERE status = 'PENDENTE';

CREATE TABLE eventos_portabilidade (
    id INTEGER PRIMARY KEY,
    chave_idempotencia TEXT NOT NULL REFERENCES solicitacoes_portabilidade (chave_idempotencia),
    ocorrido_em INTEGER NOT NULL,
    tipo TEXT NOT NULL,
    detalhe TEXT NOT NULL
) STRICT;

CREATE INDEX eventos_portabilidade_operacao ON eventos_portabilidade (chave_idempotencia, id);

INSERT INTO eventos_portabilidade (chave_idempotencia, ocorrido_em, tipo, detalhe)
SELECT chave_idempotencia, unixepoch() * 1000, 'ACOMPANHAMENTO_INICIADO',
       'Registro existente incorporado ao acompanhamento.'
FROM solicitacoes_portabilidade WHERE protocolo IS NOT NULL;

CREATE TABLE parcelas_portabilidade (
    chave_idempotencia TEXT NOT NULL REFERENCES solicitacoes_portabilidade (chave_idempotencia),
    beneficiario_id TEXT NOT NULL,
    convenio_id TEXT NOT NULL,
    parcela_id TEXT NOT NULL,
    banco TEXT,
    agencia TEXT,
    conta TEXT,
    PRIMARY KEY (chave_idempotencia, parcela_id)
) STRICT;

CREATE INDEX parcelas_portabilidade_agenda ON parcelas_portabilidade (beneficiario_id, convenio_id, parcela_id);

INSERT INTO parcelas_portabilidade (chave_idempotencia, beneficiario_id, convenio_id, parcela_id)
SELECT s.chave_idempotencia, json_extract(s.solicitacao_json, '$.beneficiarioId'),
       json_extract(s.solicitacao_json, '$.convenioId'), parcela.value
FROM solicitacoes_portabilidade s, json_each(s.solicitacao_json, '$.parcelas') parcela;
