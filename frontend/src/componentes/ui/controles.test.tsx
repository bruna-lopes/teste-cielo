// @vitest-environment jsdom

import '@testing-library/jest-dom/vitest'
import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { Botao } from './Botao'
import { CampoSelecao, CampoTexto } from './Campo'
import { Checkbox } from './Checkbox'

afterEach(cleanup)

describe('controles reutilizáveis', () => {
  it('usa botão comum por padrão e bloqueia cliques quando desabilitado', async () => {
    const usuario = userEvent.setup()
    const clicar = vi.fn()
    const { rerender } = render(<Botao onClick={clicar}>Consultar</Botao>)
    const botao = screen.getByRole('button', { name: 'Consultar' })

    expect(botao).toHaveAttribute('type', 'button')
    await usuario.click(botao)
    expect(clicar).toHaveBeenCalledTimes(1)

    rerender(<Botao type="submit" disabled onClick={clicar}>Consultar</Botao>)
    expect(botao).toHaveAttribute('type', 'submit')
    expect(botao).toBeDisabled()
    await usuario.click(botao)
    expect(clicar).toHaveBeenCalledTimes(1)
  })

  it('associa os rótulos aos campos e mantém os valores nativos do formulário', async () => {
    const usuario = userEvent.setup()
    render(
      <form aria-label="Identificação">
        <CampoTexto rotulo="Beneficiário" name="beneficiario" required />
        <CampoSelecao rotulo="Convênio" name="convenio" defaultValue="CONV-A">
          <option value="CONV-A">Convênio A</option>
          <option value="CONV-B">Convênio B</option>
        </CampoSelecao>
      </form>,
    )

    const beneficiario = screen.getByRole('textbox', { name: 'Beneficiário' })
    expect(beneficiario).toBeRequired()
    await usuario.type(beneficiario, 'BEN-002')
    await usuario.selectOptions(screen.getByRole('combobox', { name: 'Convênio' }), 'CONV-B')

    expect(screen.getByRole('form', { name: 'Identificação' }))
      .toHaveFormValues({ beneficiario: 'BEN-002', convenio: 'CONV-B' })
  })

  it('atualiza o estado indeterminado do checkbox quando recebe novas propriedades', () => {
    const { rerender } = render(<Checkbox aria-label="Marcar todas" indeterminado />)
    const checkbox = screen.getByRole('checkbox', { name: 'Marcar todas' })

    expect(checkbox).toBePartiallyChecked()

    rerender(<Checkbox aria-label="Marcar todas" checked readOnly />)

    expect(checkbox).toBeChecked()
    expect(checkbox).not.toBePartiallyChecked()
  })
})
