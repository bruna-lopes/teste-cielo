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
const opcoes = { atualizacao: 0, convenio: 'CONV-A', mostrarHistorico: true }
const pagina = { operacoes, proximoCursor: null, emAndamento: true, versaoAgenda: 0 }

beforeEach(() => {
  vi.resetAllMocks()
  vi.mocked(listarOperacoes).mockResolvedValue(pagina)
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
    const { result } = renderHook(() => useOperacoes('token-teste', opcoes))
    await waitFor(() => expect(result.current.detalhe?.id).toBe('op-a'))
    const signalAnterior = vi.mocked(consultarOperacao).mock.calls[0][2]

    act(() => result.current.selecionar('op-b'))

    expect(signalAnterior?.aborted).toBe(true)
    await waitFor(() => expect(result.current.detalhe?.id).toBe('op-b'))
    expect(result.current.idSelecionado).toBe('op-b')
  })

  it('consulta de novo após o intervalo e encerra a atualização ao desmontar a tela', async () => {
    vi.useFakeTimers()
    const { result, unmount } = renderHook(() => useOperacoes('token-teste', opcoes))

    await act(() => vi.advanceTimersByTimeAsync(0))
    expect(result.current.lista).toEqual(operacoes)
    expect(listarOperacoes).toHaveBeenCalledTimes(1)

    await act(() => vi.advanceTimersByTimeAsync(2500))
    expect(listarOperacoes).toHaveBeenCalledTimes(2)
    const signalAtual = vi.mocked(listarOperacoes).mock.calls[1][4]

    unmount()
    expect(signalAtual.aborted).toBe(true)
    await vi.advanceTimersByTimeAsync(5000)
    expect(listarOperacoes).toHaveBeenCalledTimes(2)
  })

  it('navega pelas páginas usando o cursor retornado pela API', async () => {
    vi.mocked(listarOperacoes).mockImplementation(async (_token, _limite, _convenio, cursor) => cursor
      ? { ...pagina, operacoes: [operacoes[1]] }
      : { ...pagina, operacoes: [operacoes[0]], proximoCursor: '42' })
    const { result } = renderHook(() => useOperacoes('token-teste', opcoes))
    await waitFor(() => expect(result.current.temProxima).toBe(true))

    await act(() => result.current.irParaProxima())
    expect(listarOperacoes).toHaveBeenLastCalledWith('token-teste', 10, 'CONV-A', '42', expect.any(AbortSignal))
    expect(result.current).toMatchObject({ numeroPagina: 2, idSelecionado: 'op-b', temProxima: false })

    await act(() => result.current.irParaAnterior())
    expect(result.current).toMatchObject({ numeroPagina: 1, idSelecionado: 'op-a', temProxima: true })
  })

  it('consulta só a última operação, desacelera ao finalizar e não repete o detalhe encerrado', async () => {
    vi.useFakeTimers()
    const [recente] = operacoes
    vi.mocked(listarOperacoes)
      .mockResolvedValueOnce({ ...pagina, operacoes: [recente] })
      .mockResolvedValue({ ...pagina, operacoes: [{ ...recente, status: 'CONFIRMADA' }], emAndamento: false })
    const detalhe = { id: recente.id, protocolo: null, motivoRejeicao: null, contaAtualizada: null, eventos: [] }
    vi.mocked(consultarOperacao)
      .mockResolvedValueOnce({ ...detalhe, status: 'PENDENTE' })
      .mockResolvedValue({ ...detalhe, status: 'CONFIRMADA' })
    const { rerender } = renderHook(({ atualizacao }) => useOperacoes('token-teste', {
      ...opcoes, mostrarHistorico: false, atualizacao,
    }), { initialProps: { atualizacao: 0 } })

    await act(() => vi.advanceTimersByTimeAsync(0))
    expect(listarOperacoes).toHaveBeenLastCalledWith('token-teste', 1, 'CONV-A', null, expect.any(AbortSignal))
    await act(() => vi.advanceTimersByTimeAsync(2500))
    expect(listarOperacoes).toHaveBeenCalledTimes(2)
    await act(() => vi.advanceTimersByTimeAsync(29999))
    expect(listarOperacoes).toHaveBeenCalledTimes(2)
    await act(() => vi.advanceTimersByTimeAsync(1))
    expect(listarOperacoes).toHaveBeenCalledTimes(3)
    expect(consultarOperacao).toHaveBeenCalledTimes(2)

    await act(() => rerender({ atualizacao: 1 }))
    expect(listarOperacoes).toHaveBeenCalledTimes(4)
    expect(consultarOperacao).toHaveBeenCalledTimes(2)
  })
})
