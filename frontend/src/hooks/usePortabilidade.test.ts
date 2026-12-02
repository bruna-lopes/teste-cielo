// @vitest-environment jsdom

import { act, cleanup, renderHook } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { consultarAgenda, registrarAutorizacao } from '../servico/agenda'
import type { Parcela } from '../servico/agenda'
import { ErroApi } from '../servico/http'
import { solicitarPortabilidade } from '../servico/portabilidade'
import { usePortabilidade } from './usePortabilidade'

vi.mock('../servico/agenda', () => ({ consultarAgenda: vi.fn(), registrarAutorizacao: vi.fn() }))
vi.mock('../servico/portabilidade', () => ({ solicitarPortabilidade: vi.fn() }))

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

afterEach(cleanup)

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
    vi.mocked(solicitarPortabilidade)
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

    await act(() => result.current.enviar(conta))
    await act(() => result.current.enviar({ ...conta, conta: '98765-0' }))

    const [primeira, repetida, outraConta] = vi.mocked(solicitarPortabilidade).mock.calls
    expect(primeira[1].parcelas).toEqual(['P-101', 'P-102'])
    expect(primeira[2]).toBe(repetida[2])
    expect(primeira[2]).not.toBe(outraConta[2])
    expect(result.current.erroEnvio).toBe('')
    expect(result.current.atualizacaoOperacoes).toBe(3)
  })
})
