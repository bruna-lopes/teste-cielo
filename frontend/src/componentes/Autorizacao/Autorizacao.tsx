import type { FormEvent } from 'react'
import { Botao } from '../ui/Botao'
import { CampoSelecao, CampoTexto } from '../ui/Campo'
import { Cartao } from '../ui/Cartao'
import { Checkbox } from '../ui/Checkbox'
import { Mensagem } from '../ui/Mensagem'
import { Status } from '../ui/Status'
import estilos from './Autorizacao.module.css'

type Props = {
  beneficiarioId: string
  trocarBeneficiario?: (beneficiarioId: string) => Promise<void>
  convenio: string
  trocarConvenio: (convenio: string) => void
  consentimento: boolean
  alterarConsentimento: (consentimento: boolean) => void
  autorizacao: string | null
  agendaCarregada: boolean
  carregando: boolean
  bloqueado: boolean
  erro: string
  carregarAgenda: (registrar: boolean) => Promise<void>
}

export function Autorizacao({
  beneficiarioId, trocarBeneficiario, convenio, trocarConvenio, consentimento, alterarConsentimento,
  autorizacao, agendaCarregada, carregando, bloqueado, erro, carregarAgenda,
}: Props) {
  function registrar(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    void carregarAgenda(true)
  }

  return (
    <Cartao titulo="Autorização do beneficiário" className={estilos.autorizacao}>
      <form onSubmit={registrar}>
        <fieldset className={estilos.campos} disabled={carregando || bloqueado}>
          <div className={estilos.identificacao}>
            {trocarBeneficiario ? (
              <CampoSelecao rotulo="Beneficiário" value={beneficiarioId}
                onChange={(event) => void trocarBeneficiario(event.target.value)}>
                <option value="BEN-001">BEN-001</option>
                <option value="BEN-002">BEN-002</option>
              </CampoSelecao>
            ) : <CampoTexto rotulo="Beneficiário" value={beneficiarioId} readOnly />}
            <CampoSelecao rotulo="Convênio" value={convenio} onChange={(event) => trocarConvenio(event.target.value)}>
              <option value="CONV-A">Convênio A</option>
              <option value="CONV-B">Convênio B</option>
            </CampoSelecao>
          </div>
          <label className={estilos.consentimento}>
            <Checkbox checked={consentimento} onChange={(event) => alterarConsentimento(event.target.checked)} />
            O beneficiário autorizou a consulta da agenda deste convênio.
          </label>
          <div className={estilos.acoes}>
            <Botao type="submit" disabled={!consentimento}>Registrar autorização</Botao>
            <Botao variante="secundario" onClick={() => void carregarAgenda(false)}>Consultar agenda</Botao>
          </div>
        </fieldset>
      </form>
      {carregando && <Mensagem role="status">Aguardando resposta da Central…</Mensagem>}
      {erro && <Mensagem variante="erro" role="alert">{erro}</Mensagem>}
      {(autorizacao || agendaCarregada) && (
        <p className={estilos.confirmacao} role="status">
          <Status variante="positivo">Autorização registrada</Status>
          {autorizacao && <span className={estilos.identificador}>ID {autorizacao}</span>}
        </p>
      )}
    </Cartao>
  )
}
