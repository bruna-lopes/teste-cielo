// @vitest-environment jsdom

import '@testing-library/jest-dom/vitest'
import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Parcela } from '../../servico/agenda'
import { Agenda } from './Agenda'

afterEach(cleanup)

const parcela: Parcela = {
  parcelaId: 'P-101',
  convenioId: 'CONV-A',
  valor: 180,
  dataDesconto: '2026-12-01',
  status: 'ABERTA',
}

function propriedades() {
  return {
    selecionadas: [],
    totalElegiveis: 0,
    todasSelecionadas: false,
    bloqueada: false,
    alterarSelecao: vi.fn(),
    alterarTodas: vi.fn(),
  }
}

describe('Agenda', () => {
  it('distingue agenda ainda não consultada de consulta sem resultados', () => {
    const props = propriedades()
    const { rerender } = render(<Agenda {...props} parcelas={null} />)
    expect(screen.getByText(/Consulte a agenda/)).toBeInTheDocument()

    rerender(<Agenda {...props} parcelas={[]} />)
    expect(screen.getByText(/Nenhuma parcela encontrada/)).toBeInTheDocument()
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })

  it('permite selecionar parcelas abertas e bloqueia parcelas já portadas', async () => {
    const usuario = userEvent.setup()
    const props = propriedades()
    const parcelas: Parcela[] = [parcela, { ...parcela, parcelaId: 'P-104', status: 'PORTADA' }]
    render(<Agenda {...props} parcelas={parcelas} totalElegiveis={1} />)

    const portada = screen.getByRole('checkbox', { name: 'Selecionar parcela P-104' })
    expect(portada).toBeDisabled()
    await usuario.click(portada)
    expect(props.alterarSelecao).not.toHaveBeenCalled()

    await usuario.click(screen.getByRole('checkbox', { name: 'Selecionar parcela P-101' }))
    expect(props.alterarSelecao).toHaveBeenCalledExactlyOnceWith('P-101')
    await usuario.click(screen.getByRole('checkbox', { name: 'Selecionar todas as parcelas elegíveis' }))
    expect(props.alterarTodas).toHaveBeenCalledTimes(1)
  })
})
