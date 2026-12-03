// @vitest-environment jsdom

import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, it, vi } from 'vitest'
import App from './App'
import type { DetalheOperacao, PaginaOperacoes, ResumoOperacao } from './servico/portabilidade'

const paginaVazia: PaginaOperacoes = { operacoes: [], proximoCursor: null, emAndamento: false, versaoAgenda: 0 }

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

it('registra a autorização para o beneficiário e o convênio selecionados', async () => {
  const user = userEvent.setup()
  const agenda = '/api/beneficiarios/BEN-002/agenda?convenioId=CONV-A'
  const fetchApi = vi.fn<typeof fetch>().mockImplementation(async (caminho) => {
    switch (caminho) {
      case '/api/demo/sessao/BEN-001':
        return Response.json({ beneficiarioId: 'BEN-001', token: 'demo-1' })
      case '/api/demo/sessao/BEN-002':
        return Response.json({ beneficiarioId: 'BEN-002', token: 'demo-2' })
      case '/api/autorizacoes':
        return Response.json({ id: 'autorizacao-2' }, { status: 201 })
      case agenda:
        return fetchApi.mock.calls.some(([url]) => url === '/api/autorizacoes')
          ? Response.json([{ parcelaId: 'P-201', convenioId: 'CONV-A', valor: 120, dataDesconto: '2026-12-20', status: 'ABERTA' }])
          : Response.json({ mensagem: 'Autorização necessária.' }, { status: 403 })
      default:
        if (String(caminho).startsWith('/api/portabilidades?')) return Response.json(paginaVazia)
        throw new Error(`Requisição inesperada: ${caminho}`)
    }
  })
  vi.stubGlobal('fetch', fetchApi)
  render(<App />)

  await user.selectOptions(await screen.findByRole('combobox', { name: 'Convênio' }), 'CONV-B')
  await user.selectOptions(screen.getByRole('combobox', { name: 'Beneficiário' }), 'BEN-002')
  await waitFor(() => {
    const campo = screen.getByRole<HTMLSelectElement>('combobox', { name: 'Beneficiário' })
    expect(campo.value).toBe('BEN-002')
  })
  expect(screen.getByRole<HTMLSelectElement>('combobox', { name: 'Convênio' }).value).toBe('CONV-A')
  const registrar = screen.getByRole<HTMLButtonElement>('button', { name: 'Registrar autorização' })
  expect(registrar.disabled).toBe(true)

  await user.click(screen.getByRole('button', { name: 'Consultar agenda' }))
  expect((await screen.findByRole('alert')).textContent)
    .toBe('Registre a autorização deste beneficiário para o convênio selecionado.')
  expect(fetchApi.mock.calls.some(([url]) => url === '/api/autorizacoes')).toBe(false)

  await user.click(screen.getByRole('checkbox', { name: /beneficiário autorizou/ }))
  expect(registrar.disabled).toBe(false)
  await user.click(registrar)

  expect(await screen.findByText('ID autorizacao-2')).toBeTruthy()
  expect(await screen.findByText('P-201')).toBeTruthy()
  expect(screen.queryByRole('alert')).toBeNull()
  const autorizacao = fetchApi.mock.calls.find(([url]) => url === '/api/autorizacoes')?.[1]
  expect(autorizacao?.method).toBe('POST')
  expect(autorizacao?.body).toBe(JSON.stringify({ beneficiarioId: 'BEN-002', convenioId: 'CONV-A' }))
  expect(new Headers(autorizacao?.headers).get('Authorization')).toBe('Bearer demo-2')
})

it('navega no histórico, seleciona uma operação e volta à primeira página ao reabrir a aba', async () => {
  const user = userEvent.setup()
  const confirmada: ResumoOperacao = {
    id: 'confirmada', beneficiarioId: 'BEN-001', convenioId: 'CONV-A', protocolo: 'PR-001', status: 'CONFIRMADA',
  }
  const rejeitada: ResumoOperacao = { ...confirmada, id: 'rejeitada', protocolo: 'PR-002', status: 'REJEITADA' }
  const pendente: ResumoOperacao = { ...confirmada, id: 'sem-protocolo', protocolo: null, status: 'ENVIANDO' }
  const detalhes: Record<string, DetalheOperacao> = {
    confirmada: {
      id: 'confirmada', protocolo: 'PR-001', status: 'CONFIRMADA', motivoRejeicao: null, contaAtualizada: '••••6789',
      eventos: [{ id: 1, ocorridoEm: '2026-12-03T12:00:00Z', tipo: 'CONFIRMACAO', detalhe: 'Operação confirmada pela Central' }],
    },
    rejeitada: { id: 'rejeitada', protocolo: 'PR-002', status: 'REJEITADA', motivoRejeicao: 'Conta recusada.', contaAtualizada: null, eventos: [] },
    'sem-protocolo': { id: 'sem-protocolo', protocolo: null, status: 'ENVIANDO', motivoRejeicao: null, contaAtualizada: null, eventos: [] },
  }
  vi.stubGlobal('fetch', vi.fn<typeof fetch>().mockImplementation(async (caminho) => {
    const url = new URL(String(caminho), 'http://localhost')
    if (url.pathname === '/api/demo/sessao/BEN-001') {
      return Response.json({ beneficiarioId: 'BEN-001', token: 'demo-1' })
    }
    if (url.pathname === '/api/portabilidades') {
      if (url.searchParams.has('cursor')) return Response.json({ ...paginaVazia, operacoes: [pendente] })
      if (url.searchParams.get('limite') === '10') {
        return Response.json({ ...paginaVazia, operacoes: [confirmada, rejeitada], proximoCursor: '42' })
      }
      return Response.json(paginaVazia)
    }
    const detalhe = detalhes[url.pathname.split('/').at(-1) ?? '']
    if (detalhe) return Response.json(detalhe)
    throw new Error(`Requisição inesperada: ${caminho}`)
  }))
  render(<App />)

  const historico = await screen.findByRole('button', { name: 'Histórico' })
  await user.click(historico)
  expect(historico.getAttribute('aria-current')).toBe('page')
  expect(await screen.findByText('Conta de recebimento atualizada: ••••6789')).toBeTruthy()
  expect(screen.getByRole('list', { name: 'Trilha de auditoria' }).textContent).toContain('Operação confirmada pela Central')

  await user.selectOptions(screen.getByRole('combobox', { name: 'Operação' }), 'rejeitada')
  expect(await screen.findByText('Conta recusada.')).toBeTruthy()
  expect(screen.queryByRole('list', { name: 'Trilha de auditoria' })).toBeNull()
  expect(screen.getByRole<HTMLButtonElement>('button', { name: 'Anterior' }).disabled).toBe(true)

  await user.click(screen.getByRole('button', { name: 'Próxima' }))
  expect(await screen.findByRole('option', { name: /Aguardando protocolo · sem-protocolo/ })).toBeTruthy()
  expect(screen.getByText('Página 2')).toBeTruthy()
  expect(screen.getByRole<HTMLButtonElement>('button', { name: 'Próxima' }).disabled).toBe(true)
  await user.click(screen.getByRole('button', { name: 'Anterior' }))
  expect(await screen.findByText('Conta de recebimento atualizada: ••••6789')).toBeTruthy()

  await user.click(screen.getByRole('button', { name: 'Próxima' }))
  expect(await screen.findByRole('option', { name: /Aguardando protocolo/ })).toBeTruthy()
  await user.click(screen.getByRole('button', { name: 'Nova operação' }))
  expect(screen.getByRole('heading', { name: 'Nova portabilidade' })).toBeTruthy()
  await user.click(historico)
  expect(await screen.findByRole('option', { name: /Confirmada · PR-001/ })).toBeTruthy()
  expect(screen.getByText('Página 1')).toBeTruthy()
})

it('abre o painel sem digitar token depois de ativar a demonstração', async () => {
  const fetchApi = vi.fn<typeof fetch>()
  fetchApi.mockResolvedValueOnce(new Response(null, { status: 401 }))
    .mockResolvedValueOnce(Response.json({ beneficiarioId: 'BEN-001', token: 'demo-teste' }))
    .mockImplementation(async () => Response.json({ operacoes: [], proximoCursor: null, emAndamento: false, versaoAgenda: 0 }))
  vi.stubGlobal('fetch', fetchApi)

  const { container } = render(<App />)

  expect((await screen.findByRole('alert')).textContent).toContain('perfil demo')
  expect(container.querySelector('input[type="password"]')).toBeNull()
  expect(screen.queryByRole('button', { name: 'Entrar' })).toBeNull()

  await userEvent.click(screen.getByRole('button', { name: 'Tentar novamente' }))

  expect(await screen.findByRole('heading', { name: 'Nova portabilidade' })).toBeTruthy()
  expect(screen.queryByRole('button', { name: 'Sair' })).toBeNull()
  await waitFor(() => {
    const historico = fetchApi.mock.calls.find(([caminho]) => caminho === '/api/portabilidades?limite=1&convenioId=CONV-A')
    expect(new Headers(historico?.[1]?.headers).get('Authorization')).toBe('Bearer demo-teste')
  })
})
