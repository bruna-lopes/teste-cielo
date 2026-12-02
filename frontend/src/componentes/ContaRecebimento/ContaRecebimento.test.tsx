// @vitest-environment jsdom

import '@testing-library/jest-dom/vitest'
import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ContaRecebimento } from './ContaRecebimento'

afterEach(cleanup)

function propriedades() {
  return {
    quantidadeParcelas: 0,
    totalCentavos: 0,
    enviando: false,
    bloqueada: false,
    erro: '',
    limparErro: vi.fn(),
    enviar: vi.fn(async () => {}),
  }
}

describe('ContaRecebimento', () => {
  it('desabilita o envio quando nenhuma parcela está selecionada', () => {
    render(<ContaRecebimento {...propriedades()} />)

    expect(screen.getByRole('button', { name: 'Solicitar portabilidade' })).toBeDisabled()
    expect(screen.getByText('0 parcelas selecionadas')).toBeInTheDocument()
  })

  it('envia os dados do formulário e remove espaços da agência e conta', async () => {
    const usuario = userEvent.setup()
    const props = propriedades()
    render(<ContaRecebimento {...props} quantidadeParcelas={1} totalCentavos={18000} />)

    await usuario.selectOptions(screen.getByRole('combobox', { name: 'Banco' }), '341')
    await usuario.type(screen.getByRole('textbox', { name: 'Agência' }), ' 1234 ')
    await usuario.type(screen.getByRole('textbox', { name: 'Conta' }), ' 56789-0 ')
    expect(screen.getByText(/180,00/)).toBeInTheDocument()
    await usuario.click(screen.getByRole('button', { name: 'Solicitar portabilidade' }))

    expect(props.enviar).toHaveBeenCalledExactlyOnceWith({ banco: '341', agencia: '1234', conta: '56789-0' })
  })
})
