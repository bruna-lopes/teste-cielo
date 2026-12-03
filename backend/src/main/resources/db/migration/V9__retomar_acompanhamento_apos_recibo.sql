UPDATE solicitacoes_portabilidade AS s
SET status = 'PENDENTE', proxima_consulta_em = 0, tentativas = 0
WHERE s.status = 'EM_RECONCILIACAO' AND s.protocolo IS NOT NULL
  AND (
      SELECT e.tipo FROM eventos_portabilidade e
      WHERE e.chave_idempotencia = s.chave_idempotencia
        AND e.tipo IN ('PROTOCOLO_RECEBIDO', 'EM_RECONCILIACAO')
      ORDER BY e.id DESC LIMIT 1
  ) = 'PROTOCOLO_RECEBIDO';
