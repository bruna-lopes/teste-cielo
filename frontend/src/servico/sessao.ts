import { ErroApi, requisitar } from './http'

export type Sessao = {
  beneficiarioId: string
  token: string
}

export async function consultarDemonstracao(beneficiarioId: string, signal?: AbortSignal): Promise<Sessao | null> {
  try {
    return await requisitar<Sessao>(`/api/demo/sessao/${encodeURIComponent(beneficiarioId)}`, { signal })
  } catch (falha) {
    if (falha instanceof ErroApi && [401, 403, 404].includes(falha.status)) return null
    throw falha
  }
}
