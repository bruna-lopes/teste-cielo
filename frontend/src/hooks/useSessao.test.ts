// @vitest-environment jsdom

import { act, cleanup, renderHook, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ErroApi } from '../servico/http'
import { autenticar, consultarDemonstracao } from '../servico/sessao'
import { useSessao } from './useSessao'

vi.mock('../servico/sessao', () => ({ autenticar: vi.fn(), consultarDemonstracao: vi.fn() }))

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
    expect(autenticar).not.toHaveBeenCalled()
  })

  it('aceita autenticação e permite sair quando a demonstração está desativada', async () => {
    const sessao = { beneficiarioId: 'BEN-001', token: 'acesso-teste' }
    vi.mocked(consultarDemonstracao).mockResolvedValue(null)
    vi.mocked(autenticar).mockRejectedValueOnce(new ErroApi(401)).mockResolvedValueOnce(sessao)
    const { result } = renderHook(useSessao)

    await waitFor(() => expect(result.current.estado).toEqual({ modo: 'protegido' }))
    await act(() => result.current.entrar('token-inválido'))
    expect(result.current.erro).toBe('Token de acesso inválido.')
    expect(result.current.estado).toEqual({ modo: 'protegido' })

    await act(() => result.current.entrar(sessao.token))
    expect(result.current.estado).toEqual({ modo: 'autenticado', sessao })
    expect(result.current.erro).toBe('')

    act(() => result.current.sair())
    expect(result.current.estado).toEqual({ modo: 'protegido' })
  })

  it('permite tentar de novo se o backend estiver indisponível no primeiro acesso', async () => {
    vi.mocked(consultarDemonstracao).mockRejectedValueOnce(new ErroApi(503)).mockResolvedValueOnce(null)
    const { result } = renderHook(useSessao)

    await waitFor(() => expect(result.current.estado).toEqual({ modo: 'indisponivel' }))
    act(() => result.current.tentarNovamente())
    await waitFor(() => expect(result.current.estado).toEqual({ modo: 'protegido' }))
    expect(consultarDemonstracao).toHaveBeenCalledTimes(2)
  })
})
