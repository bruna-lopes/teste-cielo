// @vitest-environment jsdom

import { act, cleanup, renderHook, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { consultarOperacao, listarOperacoes } from '../servico/portabilidade'
import type { ResumoOperacao } from '../servico/portabilidade'
import { useOperacoes } from './useOperacoes'

vi.mock('../servico/portabilidade', () => ({ consultarOperacao: vi.fn(), listarOperacoes: vi.fn() }))

const operacoes: ResumoOperacao[] = [
  { id: 'op-a', beneficiarioId: 'BEN-001', convenioId: 'CONV-A', protocolo: 'PROTOCOLO-A', status: 'PENDENTE' },
  { id: 'op-b', beneficiarioId: 'BEN-001', convenioId: 'CONV-B', protocolo: 'PROTOCOLO-B', status: 'PENDENTE' },
]

beforeEach(() => {
  vi.resetAllMocks()
  vi.mocked(listarOperacoes).mockResolvedValue(operacoes)
  vi.mocked(consultarOperacao).mockImplementation(async (_, id) => ({
    id,
    protocolo: null,
    status: 'PENDENTE',
    motivoRejeicao: null,
    contaAtualizada: null,
    eventos: [],
  }))
})

afterEach(() => {
  cleanup()
  vi.useRealTimers()
})

describe('useOperacoes', () => {
  it('carrega a primeira operação e cancela a consulta anterior ao trocar a seleção', async () => {
    const { result } = renderHook(() => useOperacoes('token-teste', 0))
    await waitFor(() => expect(result.current.detalhe?.id).toBe('op-a'))
    const signalAnterior = vi.mocked(consultarOperacao).mock.calls[0][2]

    act(() => result.current.selecionar('op-b'))

    expect(signalAnterior.aborted).toBe(true)
    await waitFor(() => expect(result.current.detalhe?.id).toBe('op-b'))
    expect(result.current.idSelecionado).toBe('op-b')
  })

  it('consulta de novo após o intervalo e encerra a atualização ao desmontar a tela', async () => {
    vi.useFakeTimers()
    const { result, unmount } = renderHook(() => useOperacoes('token-teste', 0))

    await act(() => vi.advanceTimersByTimeAsync(0))
    expect(result.current.lista).toEqual(operacoes)
    expect(listarOperacoes).toHaveBeenCalledTimes(1)

    await act(() => vi.advanceTimersByTimeAsync(2500))
    expect(listarOperacoes).toHaveBeenCalledTimes(2)
    const signalAtual = vi.mocked(listarOperacoes).mock.calls[1][1]

    unmount()
    expect(signalAtual.aborted).toBe(true)
    await vi.advanceTimersByTimeAsync(5000)
    expect(listarOperacoes).toHaveBeenCalledTimes(2)
  })
})
