import { enviarJson, requisitar } from './http'

export type Parcela = {
  parcelaId: string
  convenioId: string
  valor: number
  dataDesconto: string
  status: 'ABERTA' | 'EM_PORTABILIDADE' | 'PORTADA'
}

export type IdentificacaoAgenda = {
  beneficiarioId: string
  convenioId: string
}

export function registrarAutorizacao(token: string, identificacao: IdentificacaoAgenda) {
  return requisitar<{ id: string }>('/api/autorizacoes', enviarJson(identificacao), token)
}

export function consultarAgenda(token: string, { beneficiarioId, convenioId }: IdentificacaoAgenda, signal?: AbortSignal) {
  const parametros = new URLSearchParams({ convenioId })
  return requisitar<Parcela[]>(
    `/api/beneficiarios/${encodeURIComponent(beneficiarioId)}/agenda?${parametros}`,
    { signal },
    token,
  )
}
