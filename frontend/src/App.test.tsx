// @vitest-environment jsdom

import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, it, vi } from 'vitest'
import App from './App'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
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
