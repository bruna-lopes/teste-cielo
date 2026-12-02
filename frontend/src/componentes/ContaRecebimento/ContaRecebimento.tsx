import type { FormEvent } from 'react'
import { moeda } from '../../formatacao'
import type { ContaBancaria } from '../../servico/portabilidade'
import { Botao } from '../ui/Botao'
import { CampoSelecao, CampoTexto } from '../ui/Campo'
import { Cartao } from '../ui/Cartao'
import { Mensagem } from '../ui/Mensagem'
import estilos from './ContaRecebimento.module.css'

type Props = {
  quantidadeParcelas: number
  totalCentavos: number
  enviando: boolean
  bloqueada: boolean
  erro: string
  limparErro: () => void
  enviar: (contaRecebimento: ContaBancaria) => Promise<void>
}

export function ContaRecebimento({ quantidadeParcelas, totalCentavos, enviando, bloqueada, erro, limparErro, enviar }: Props) {
  function solicitar(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const dados = new FormData(event.currentTarget)
    void enviar({
      banco: String(dados.get('banco') ?? ''),
      agencia: String(dados.get('agencia') ?? '').trim(),
      conta: String(dados.get('conta') ?? '').trim(),
    })
  }

  return (
    <Cartao titulo="Conta de recebimento">
      <form onSubmit={solicitar} onChange={limparErro}>
        <fieldset className={estilos.campos} disabled={bloqueada}>
          <CampoSelecao rotulo="Banco" name="banco" defaultValue="001" required>
            <option value="001">001 — Banco do Brasil</option>
            <option value="104">104 — Caixa Econômica Federal</option>
            <option value="341">341 — Itaú</option>
          </CampoSelecao>
          <div className={estilos.dadosConta}>
            <CampoTexto rotulo="Agência" name="agencia" placeholder="1234" required />
            <CampoTexto rotulo="Conta" name="conta" placeholder="56789-0" required />
          </div>
          <div className={estilos.resumo} aria-live="polite">
            <span>{quantidadeParcelas === 1 ? '1 parcela selecionada' : `${quantidadeParcelas} parcelas selecionadas`}</span>
            <strong>{moeda.format(totalCentavos / 100)}</strong>
          </div>
          <Botao type="submit" larguraTotal disabled={quantidadeParcelas === 0}>
            {enviando ? 'Enviando…' : 'Solicitar portabilidade'}
          </Botao>
        </fieldset>
        {erro && <Mensagem variante="erro" role="alert">{erro}</Mensagem>}
      </form>
    </Cartao>
  )
}
