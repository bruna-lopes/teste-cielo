import { enviarJson, requisitar } from './http'
import type { IdentificacaoAgenda } from './agenda'

export type ContaBancaria = {
  banco: string
  agencia: string
  conta: string
}

export type PedidoPortabilidade = IdentificacaoAgenda & {
  parcelas: string[]
  credorCessionario: string
  contaRecebimento: ContaBancaria
}

export type StatusOperacao = 'ENVIANDO' | 'PENDENTE' | 'EM_RECONCILIACAO' | 'CONFIRMADA' | 'REJEITADA'

export type ResumoOperacao = IdentificacaoAgenda & {
  id: string
  protocolo: string | null
  status: StatusOperacao
}

export type DetalheOperacao = {
  id: string
  protocolo: string | null
  status: StatusOperacao
  motivoRejeicao: string | null
  contaAtualizada: string | null
  eventos: { id: number; ocorridoEm: string; tipo: string; detalhe: string }[]
}

export type PaginaOperacoes = {
  operacoes: ResumoOperacao[]
  proximoCursor: string | null
  emAndamento: boolean
  versaoAgenda: number
}

type Recibo = { protocolo: string; status: 'PENDENTE' }

export function solicitarPortabilidade(token: string, pedido: PedidoPortabilidade, chave: string) {
  return requisitar<Recibo>('/api/portabilidades', enviarJson(pedido, { 'Idempotency-Key': chave }), token)
}

export function listarOperacoes(token: string, limite: number, convenioId: string, cursor: string | null, signal: AbortSignal) {
  const parametros = new URLSearchParams({ limite: String(limite), convenioId })
  if (cursor !== null) parametros.set('cursor', cursor)
  return requisitar<PaginaOperacoes>(`/api/portabilidades?${parametros}`, { signal }, token)
}

export function consultarOperacao(token: string, id: string, signal?: AbortSignal) {
  return requisitar<DetalheOperacao>(`/api/portabilidades/${encodeURIComponent(id)}`, { signal }, token)
}
