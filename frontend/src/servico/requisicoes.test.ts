import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { consultarAgenda, registrarAutorizacao } from './agenda'
import { ErroApi, mensagemDaFalha } from './http'
import { consultarOperacao, listarOperacoes, solicitarPortabilidade } from './portabilidade'
import { autenticar, consultarDemonstracao } from './sessao'

const fetchApi = vi.fn<typeof fetch>()

beforeEach(() => {
  fetchApi.mockReset()
  vi.stubGlobal('fetch', fetchApi)
})

afterEach(() => {
  vi.unstubAllGlobals()
})

function requisicao() {
  expect(fetchApi).toHaveBeenCalledTimes(1)
  const [caminho, opcoes] = fetchApi.mock.calls[0]
  return { caminho, opcoes, headers: new Headers(opcoes?.headers) }
}

describe('serviços do frontend', () => {
  it('abre a sessão de demonstração com o identificador codificado e sem enviar credenciais', async () => {
    const sessao = { beneficiarioId: 'BEN/001', token: 'demo-teste' }
    const { signal } = new AbortController()
    fetchApi.mockResolvedValue(Response.json(sessao))

    await expect(consultarDemonstracao(sessao.beneficiarioId, signal)).resolves.toEqual(sessao)

    const { caminho, opcoes, headers } = requisicao()
    expect(caminho).toBe('/api/demo/sessao/BEN%2F001')
    expect(opcoes).toMatchObject({ signal, credentials: 'omit', cache: 'no-store' })
    expect(headers.has('Authorization')).toBe(false)
  })

  it.each([401, 403, 404])('usa o acesso protegido quando a rota de demonstração retorna %i', async (status) => {
    fetchApi.mockResolvedValue(new Response(null, { status }))

    await expect(consultarDemonstracao('BEN-001')).resolves.toBeNull()
  })

  it('mantém indisponibilidade da API distinta da ausência do perfil de demonstração', async () => {
    fetchApi.mockResolvedValue(new Response(null, { status: 503 }))

    await expect(consultarDemonstracao('BEN-001')).rejects.toMatchObject({ status: 503 })
  })

  it('autentica com Bearer e combina a identidade da resposta com o token em memória', async () => {
    fetchApi.mockResolvedValue(Response.json({ beneficiarioId: 'BEN-001' }))

    await expect(autenticar('token-teste')).resolves.toEqual({ beneficiarioId: 'BEN-001', token: 'token-teste' })

    const { caminho, headers } = requisicao()
    expect(caminho).toBe('/api/sessao')
    expect(headers.get('Authorization')).toBe('Bearer token-teste')
  })

  it('registra a autorização em JSON e consulta a agenda com os parâmetros codificados', async () => {
    const identificacao = { beneficiarioId: 'BEN/001', convenioId: 'CONV+A' }
    fetchApi.mockResolvedValueOnce(Response.json({ id: 'opt-in' }))
      .mockResolvedValueOnce(Response.json([]))

    await expect(registrarAutorizacao('token-teste', identificacao)).resolves.toEqual({ id: 'opt-in' })
    await expect(consultarAgenda('token-teste', identificacao)).resolves.toEqual([])

    const [[rotaRegistro, registro], [rotaAgenda, agenda]] = fetchApi.mock.calls
    expect(rotaRegistro).toBe('/api/autorizacoes')
    expect(registro).toMatchObject({ method: 'POST', body: JSON.stringify(identificacao) })
    expect(new Headers(registro?.headers).get('Content-Type')).toBe('application/json')
    expect(rotaAgenda).toBe('/api/beneficiarios/BEN%2F001/agenda?convenioId=CONV%2BA')
    expect(new Headers(agenda?.headers).get('Authorization')).toBe('Bearer token-teste')
  })

  it('envia a chave de idempotência com o pedido de portabilidade', async () => {
    const pedido = {
      beneficiarioId: 'BEN-001',
      convenioId: 'CONV-A',
      parcelas: ['P-101'],
      credorCessionario: 'CREDOR-DEMO',
      contaRecebimento: { banco: '001', agencia: '1234', conta: '56789-0' },
    }
    fetchApi.mockResolvedValue(Response.json({ protocolo: 'PROTOCOLO-TESTE', status: 'PENDENTE' }, { status: 202 }))

    await expect(solicitarPortabilidade('token-teste', pedido, 'chave-teste')).resolves.toMatchObject({ status: 'PENDENTE' })

    const { caminho, headers, opcoes } = requisicao()
    expect(caminho).toBe('/api/portabilidades')
    expect(opcoes).toMatchObject({ method: 'POST', body: JSON.stringify(pedido) })
    expect(headers.get('Idempotency-Key')).toBe('chave-teste')
    expect(headers.get('Authorization')).toBe('Bearer token-teste')
  })

  it('propaga cancelamento e identidade às consultas do histórico', async () => {
    const { signal } = new AbortController()
    fetchApi.mockResolvedValueOnce(Response.json([]))
      .mockResolvedValueOnce(Response.json({ id: 'operação/1' }))

    await listarOperacoes('token-teste', signal)
    await consultarOperacao('token-teste', 'operação/1', signal)

    const [[lista, opcoesLista], [detalhe, opcoesDetalhe]] = fetchApi.mock.calls
    expect(lista).toBe('/api/portabilidades')
    expect(detalhe).toBe('/api/portabilidades/opera%C3%A7%C3%A3o%2F1')
    for (const opcoes of [opcoesLista, opcoesDetalhe]) {
      expect(opcoes?.signal).toBe(signal)
      expect(new Headers(opcoes?.headers).get('Authorization')).toBe('Bearer token-teste')
    }
  })

  it('distingue timeout, indisponibilidade, resposta inesperada e falha de rede', () => {
    const mensagemDeRede = 'Falha de rede.'
    expect(mensagemDaFalha(new ErroApi(502), mensagemDeRede)).toContain('resposta inesperada')
    expect(mensagemDaFalha(new ErroApi(503), mensagemDeRede)).toContain('indisponível')
    expect(mensagemDaFalha(new ErroApi(504), mensagemDeRede)).toMatch(/demorou.*recuperação automática/)
    expect(mensagemDaFalha(new TypeError('Failed to fetch'), mensagemDeRede)).toBe(mensagemDeRede)
  })
})
