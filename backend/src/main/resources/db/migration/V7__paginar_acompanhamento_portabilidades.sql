CREATE INDEX solicitacoes_beneficiario_em_andamento
    ON solicitacoes_portabilidade (json_extract(solicitacao_json, '$.beneficiarioId'))
    WHERE status IN ('ENVIANDO', 'PENDENTE', 'EM_RECONCILIACAO');

CREATE TABLE versoes_agenda_portabilidade (
    beneficiario_id TEXT NOT NULL,
    convenio_id TEXT NOT NULL,
    versao INTEGER NOT NULL,
    PRIMARY KEY (beneficiario_id, convenio_id)
) STRICT, WITHOUT ROWID;

CREATE TRIGGER versao_agenda_ao_registrar AFTER INSERT ON solicitacoes_portabilidade
WHEN json_extract(NEW.solicitacao_json, '$.beneficiarioId') IS NOT NULL
 AND json_extract(NEW.solicitacao_json, '$.convenioId') IS NOT NULL
BEGIN
    INSERT INTO versoes_agenda_portabilidade (beneficiario_id, convenio_id, versao)
    VALUES (json_extract(NEW.solicitacao_json, '$.beneficiarioId'), json_extract(NEW.solicitacao_json, '$.convenioId'), 1)
    ON CONFLICT (beneficiario_id, convenio_id) DO UPDATE SET versao = versao + 1;
END;

CREATE TRIGGER versao_agenda_ao_mudar_status AFTER UPDATE OF status ON solicitacoes_portabilidade
WHEN OLD.status <> NEW.status
 AND json_extract(NEW.solicitacao_json, '$.beneficiarioId') IS NOT NULL
 AND json_extract(NEW.solicitacao_json, '$.convenioId') IS NOT NULL
BEGIN
    INSERT INTO versoes_agenda_portabilidade (beneficiario_id, convenio_id, versao)
    VALUES (json_extract(NEW.solicitacao_json, '$.beneficiarioId'), json_extract(NEW.solicitacao_json, '$.convenioId'), 1)
    ON CONFLICT (beneficiario_id, convenio_id) DO UPDATE SET versao = versao + 1;
END;
