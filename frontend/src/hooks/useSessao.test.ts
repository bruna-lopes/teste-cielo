// @vitest-environment jsdom

import { act, cleanup, renderHook, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ErroApi } from '../servico/http'
import { consultarDemonstracao } from '../servico/sessao'
import { useSessao } from './useSessao'

vi.mock('../servico/sessao', () => ({ consultarDemonstracao: vi.fn() }))

beforeEach(() => {
  vi.resetAllMocks()
})
afterEach(cleanup)

describe('useSessao', () => {
  it('abre com BEN-001 e permite trocar para BEN-002 sem autenticação manual', async () => {
    const inicial = { beneficiarioId: 'BEN-001', token: 'demo-a' }
    const outra = { beneficiarioId: 'BEN-002', token: 'demo-b' }
    vi.mocked(consultarDemonstracao).mockResolvedValueOnce(inicial).mockResolvedValueOnce(outra)
    const { result } = renderHook(useSessao)

    await waitFor(() => expect(result.current.estado).toEqual({ modo: 'demo', sessao: inicial }))
    expect(consultarDemonstracao).toHaveBeenNthCalledWith(1, 'BEN-001', expect.any(AbortSignal))
    await act(() => result.current.trocarBeneficiario('BEN-002'))
    expect(result.current.estado).toEqual({ modo: 'demo', sessao: outra })
  })

  it('permite tentar de novo se o backend estiver indisponível no primeiro acesso', async () => {
    const sessao = { beneficiarioId: 'BEN-001', token: 'demo-a' }
    vi.mocked(consultarDemonstracao).mockRejectedValueOnce(new ErroApi(503)).mockResolvedValueOnce(sessao)
    const { result } = renderHook(useSessao)

    await waitFor(() => expect(result.current.estado).toEqual({ modo: 'indisponivel' }))
    act(() => result.current.tentarNovamente())
    await waitFor(() => expect(result.current.estado).toEqual({ modo: 'demo', sessao }))
    expect(consultarDemonstracao).toHaveBeenCalledTimes(2)
  })
})
