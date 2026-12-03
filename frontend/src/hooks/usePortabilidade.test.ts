// @vitest-environment jsdom

import { act, cleanup, renderHook } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { consultarAgenda, registrarAutorizacao } from '../servico/agenda'
import type { Parcela } from '../servico/agenda'
import { ErroApi } from '../servico/http'
import { consultarOperacao, listarOperacoes, solicitarPortabilidade } from '../servico/portabilidade'
import type { ResumoOperacao } from '../servico/portabilidade'
import { useOperacoes } from './useOperacoes'
import { usePortabilidade } from './usePortabilidade'

vi.mock('../servico/agenda', () => ({ consultarAgenda: vi.fn(), registrarAutorizacao: vi.fn() }))
vi.mock('../servico/portabilidade', () => ({ consultarOperacao: vi.fn(), listarOperacoes: vi.fn(), solicitarPortabilidade: vi.fn() }))

const sessao = { beneficiarioId: 'BEN-001', token: 'token-teste' }
const conta = { banco: '001', agencia: '1234', conta: '56789-0' }
const base = { convenioId: 'CONV-A', dataDesconto: '2026-12-01' }
const parcelas: Parcela[] = [
  { ...base, parcelaId: 'P-102', valor: 40.04, status: 'ABERTA' },
  { ...base, parcelaId: 'P-101', valor: 10.01, status: 'ABERTA' },
  { ...base, parcelaId: 'P-104', valor: 95, status: 'PORTADA' },
]

beforeEach(() => {
  vi.resetAllMocks()
  vi.mocked(consultarAgenda).mockResolvedValue(parcelas)
})

afterEach(() => {
  cleanup()
  vi.useRealTimers()
})

describe('usePortabilidade', () => {
  it('registra o opt-in só após consentimento e limpa agenda e seleção ao trocar de convênio', async () => {
    vi.mocked(registrarAutorizacao).mockResolvedValue({ id: 'opt-in-teste' })
    const { result } = renderHook(() => usePortabilidade(sessao))

    await act(() => result.current.carregarAgenda(true))
    expect(registrarAutorizacao).not.toHaveBeenCalled()
    expect(consultarAgenda).not.toHaveBeenCalled()

    act(() => result.current.setConsentimento(true))
    await act(() => result.current.carregarAgenda(true))

    const identificacao = { beneficiarioId: 'BEN-001', convenioId: 'CONV-A' }
    expect(registrarAutorizacao).toHaveBeenCalledExactlyOnceWith(sessao.token, identificacao)
    expect(consultarAgenda).toHaveBeenCalledExactlyOnceWith(sessao.token, identificacao)
    expect(result.current.autorizacao).toBe('opt-in-teste')
    expect(result.current.consentimento).toBe(false)

    act(() => result.current.alterarSelecao('P-101'))
    expect(result.current.totalCentavos).toBe(1001)
    act(() => result.current.trocarConvenio('CONV-B'))

    expect(result.current).toMatchObject({
      convenio: 'CONV-B',
      autorizacao: null,
      agenda: null,
      selecionadas: [],
      totalCentavos: 0,
    })
  })

  it('seleciona só as parcelas abertas e soma em centavos', async () => {
    const { result } = renderHook(() => usePortabilidade(sessao))
    await act(() => result.current.carregarAgenda(false))
    expect(registrarAutorizacao).not.toHaveBeenCalled()

    act(() => result.current.alterarTodas())
    expect(result.current).toMatchObject({
      selecionadas: ['P-102', 'P-101'],
      totalCentavos: 5005,
      todasSelecionadas: true,
    })

    act(() => result.current.alterarTodas())
    expect(result.current).toMatchObject({ selecionadas: [], totalCentavos: 0, todasSelecionadas: false })
  })

  it('reaproveita a chave após timeout para o mesmo pedido e gera uma nova ao mudar a conta', async () => {
    vi.mocked(consultarOperacao).mockRejectedValue(new ErroApi(404))
    vi.mocked(solicitarPortabilidade)
      .mockRejectedValueOnce(new ErroApi(504))
      .mockRejectedValueOnce(new ErroApi(504))
      .mockResolvedValue({ protocolo: 'protocolo-teste', status: 'PENDENTE' })
    const { result } = renderHook(() => usePortabilidade(sessao))

    await act(() => result.current.enviar(conta))
    expect(solicitarPortabilidade).not.toHaveBeenCalled()

    await act(() => result.current.carregarAgenda(false))
    act(() => result.current.alterarTodas())
    await act(() => result.current.enviar(conta))

    expect(result.current.erroEnvio).toContain('recuperação automática')
    expect(result.current.atualizacaoOperacoes).toBe(1)

    await act(() => result.current.enviar({ ...conta, conta: '98765-0' }))
    await act(() => result.current.enviar(conta))

    const [primeira, outraConta, repetida] = vi.mocked(solicitarPortabilidade).mock.calls
    expect(primeira[1].parcelas).toEqual(['P-101', 'P-102'])
    expect(consultarOperacao).toHaveBeenCalledExactlyOnceWith(sessao.token, primeira[2])
    expect(primeira[2]).toBe(repetida[2])
    expect(primeira[2]).not.toBe(outraConta[2])
    expect(result.current.erroEnvio).toBe('')
    expect(result.current.atualizacaoOperacoes).toBe(3)
  })

  it.each(['PORTADA', 'ABERTA'] as const)('bloqueia a parcela enviada e atualiza seu status para %s', async (statusFinal) => {
    vi.mocked(solicitarPortabilidade).mockResolvedValue({ protocolo: 'protocolo-teste', status: 'PENDENTE' })
    const [parcela, ...demais] = parcelas
    vi.mocked(consultarAgenda)
      .mockResolvedValueOnce(parcelas)
      .mockResolvedValueOnce([{ ...parcela, status: 'EM_PORTABILIDADE' }, ...demais])
      .mockResolvedValueOnce([{ ...parcela, status: statusFinal }, ...demais])
    const { result } = renderHook(() => usePortabilidade(sessao))

    await act(() => result.current.carregarAgenda(false))
    act(() => result.current.alterarSelecao(parcela.parcelaId))
    await act(() => result.current.enviar(conta))

    expect(result.current.agenda?.[0].status).toBe('EM_PORTABILIDADE')
    expect(result.current.selecionadas).toEqual([])
    expect(result.current.elegiveis).toEqual(['P-101'])
    act(() => result.current.alterarSelecao(parcela.parcelaId))
    await act(() => result.current.enviar(conta))
    expect(solicitarPortabilidade).toHaveBeenCalledTimes(1)

    act(() => result.current.alterarSelecao('P-101'))
    await act(() => result.current.invalidarAgenda())
    expect(result.current.agenda?.[0].status).toBe(statusFinal)
    expect(result.current.elegiveis.includes(parcela.parcelaId)).toBe(statusFinal === 'ABERTA')
    expect(result.current.selecionadas).toEqual(['P-101'])

    expect(consultarAgenda).toHaveBeenCalledTimes(3)
  })

  it('bloqueia a agenda após falha na atualização e mantém só as parcelas abertas quando a consulta volta', async () => {
    vi.useFakeTimers()
    vi.mocked(solicitarPortabilidade).mockRejectedValue(new ErroApi(504))
    const [reservada, ...demais] = parcelas
    vi.mocked(consultarAgenda)
      .mockResolvedValueOnce(parcelas)
      .mockRejectedValueOnce(new Error('Conexão indisponível'))
      .mockResolvedValueOnce([{ ...reservada, status: 'EM_PORTABILIDADE' }, ...demais])
    const { result } = renderHook(() => usePortabilidade(sessao))

    await act(() => result.current.carregarAgenda(false))
    act(() => result.current.alterarTodas())
    await act(() => result.current.enviar(conta))

    expect(result.current).toMatchObject({ agenda: null, elegiveis: [], selecionadas: [] })
    expect(result.current.erroAgenda).toContain('atualizar a agenda')
    await act(() => result.current.enviar(conta))
    expect(solicitarPortabilidade).toHaveBeenCalledTimes(1)

    await act(() => vi.advanceTimersByTimeAsync(2500))
    expect(result.current).toMatchObject({ elegiveis: ['P-101'], selecionadas: ['P-101'], erroAgenda: '' })
  })

  it('atualiza a agenda quando muda a versão do convênio, mesmo com a operação fora da página', async () => {
    vi.useFakeTimers()
    const recente: ResumoOperacao = {
      id: 'recente', protocolo: null, status: 'PENDENTE', beneficiarioId: sessao.beneficiarioId, convenioId: 'CONV-B',
    }
    const pagina = { operacoes: [recente], proximoCursor: '42', emAndamento: true, versaoAgenda: 1 }
    const recenteConfirmada = { ...recente, status: 'CONFIRMADA' } as const
    vi.mocked(listarOperacoes)
      .mockResolvedValueOnce(pagina)
      .mockResolvedValueOnce({ ...pagina, operacoes: [recenteConfirmada] })
      .mockResolvedValue({ ...pagina, operacoes: [recenteConfirmada], versaoAgenda: 2 })
    const detalheRecente = {
      id: recente.id, status: 'PENDENTE', protocolo: null, motivoRejeicao: null, contaAtualizada: null, eventos: [],
    } as const
    vi.mocked(consultarOperacao)
      .mockResolvedValueOnce({ ...detalheRecente, eventos: [] })
      .mockResolvedValue({ ...detalheRecente, status: 'CONFIRMADA', eventos: [] })
    const [reservada, ...demais] = parcelas
    vi.mocked(consultarAgenda)
      .mockResolvedValueOnce(parcelas)
      .mockResolvedValueOnce([{ ...reservada, status: 'EM_PORTABILIDADE' }, ...demais])
    const { result } = renderHook(() => {
      const dados = usePortabilidade(sessao)
      useOperacoes(sessao.token, { atualizacao: dados.atualizacaoOperacoes, convenio: dados.convenio, aoMudarAgenda: dados.invalidarAgenda })
      return dados
    })

    await act(() => vi.advanceTimersByTimeAsync(0))
    await act(() => result.current.carregarAgenda(false))
    act(() => result.current.alterarTodas())
    await act(() => vi.advanceTimersByTimeAsync(2500))
    expect(consultarAgenda).toHaveBeenCalledTimes(1)

    await act(() => vi.advanceTimersByTimeAsync(2500))
    expect(result.current.agenda?.[0].status).toBe('EM_PORTABILIDADE')
    expect(result.current.selecionadas).toEqual(['P-101'])

    await act(() => vi.advanceTimersByTimeAsync(2500))
    expect(consultarAgenda).toHaveBeenCalledTimes(2)
  })

  it('usa uma nova chave para o mesmo pedido após rejeição de uma operação com protocolo', async () => {
    vi.mocked(consultarAgenda)
      .mockResolvedValueOnce(parcelas)
      .mockResolvedValueOnce(parcelas.map((parcela) => parcela.status === 'ABERTA'
        ? { ...parcela, status: 'EM_PORTABILIDADE' }
        : parcela))
    vi.mocked(solicitarPortabilidade)
      .mockResolvedValueOnce({ protocolo: 'protocolo-anterior', status: 'PENDENTE' })
      .mockResolvedValueOnce({ protocolo: 'protocolo-novo', status: 'PENDENTE' })
    const { result } = renderHook(() => usePortabilidade(sessao))

    await act(() => result.current.carregarAgenda(false))
    act(() => result.current.alterarTodas())
    await act(() => result.current.enviar(conta))

    const [primeira] = vi.mocked(solicitarPortabilidade).mock.calls
    vi.mocked(consultarOperacao).mockResolvedValue({
      id: primeira[2],
      protocolo: 'protocolo-anterior',
      status: 'REJEITADA',
      motivoRejeicao: 'Solicitação rejeitada pela Central.',
      contaAtualizada: null,
      eventos: [],
    })

    await act(() => result.current.carregarAgenda(false))
    act(() => result.current.alterarTodas())
    await act(() => result.current.enviar(conta))

    const [, nova] = vi.mocked(solicitarPortabilidade).mock.calls
    expect(nova[1]).toEqual(primeira[1])
    expect(nova[2]).not.toBe(primeira[2])
    expect(consultarOperacao).toHaveBeenCalledExactlyOnceWith(sessao.token, primeira[2])
  })
})
