import { useState } from 'react'
import { useOperacoes } from '../../hooks/useOperacoes'
import { usePortabilidade } from '../../hooks/usePortabilidade'
import type { Sessao } from '../../servico/sessao'
import { Agenda } from '../Agenda/Agenda'
import { Autorizacao } from '../Autorizacao/Autorizacao'
import { ContaRecebimento } from '../ContaRecebimento/ContaRecebimento'
import { Navegacao } from '../Navegacao/Navegacao'
import type { Aba } from '../Navegacao/Navegacao'
import { Operacoes } from '../Operacoes/Operacoes'
import { Mensagem } from '../ui/Mensagem'
import estilos from './Painel.module.css'

type Props = {
  sessao: Sessao
  trocarBeneficiario: (beneficiarioId: string) => Promise<void>
  trocando: boolean
  erroAcesso: string
}

export function Painel({ sessao, trocarBeneficiario, trocando, erroAcesso }: Props) {
  const [aba, setAba] = useState<Aba>('nova')
  const dados = usePortabilidade(sessao)
  const operacoes = useOperacoes(sessao.token, {
    atualizacao: dados.atualizacaoOperacoes,
    convenio: dados.convenio,
    mostrarHistorico: aba === 'historico',
    aoMudarAgenda: dados.invalidarAgenda,
  })
  const bloqueado = dados.enviando || trocando

  function selecionarAba(novaAba: Aba) {
    if (novaAba !== aba) operacoes.irParaPrimeira()
    setAba(novaAba)
  }

  return (
    <div className={estilos.layout}>
      <Navegacao aba={aba} selecionarAba={selecionarAba} />
      <main className={estilos.conteudo}>
        <header className={estilos.cabecalho}>
          <h1>{aba === 'nova' ? 'Nova portabilidade' : 'Histórico'}</h1>
          <span className={estilos.demo}>Dados de demonstração</span>
        </header>
        {erroAcesso && <Mensagem variante="erro" role="alert">{erroAcesso}</Mensagem>}

        {aba === 'historico' ? (
          <Operacoes mostrarLista dados={operacoes} />
        ) : (
          <>
            <Autorizacao
              beneficiarioId={sessao.beneficiarioId}
              trocarBeneficiario={trocarBeneficiario}
              convenio={dados.convenio}
              trocarConvenio={dados.trocarConvenio}
              consentimento={dados.consentimento}
              alterarConsentimento={dados.setConsentimento}
              autorizacao={dados.autorizacao}
              agendaCarregada={dados.agenda !== null}
              carregando={dados.carregando}
              bloqueado={bloqueado}
              erro={dados.erroAgenda}
              carregarAgenda={dados.carregarAgenda}
            />
            <div className={estilos.areaOperacao}>
              <div className={estilos.colunaAgenda}>
                <Agenda
                  parcelas={dados.agenda}
                  selecionadas={dados.selecionadas}
                  totalElegiveis={dados.elegiveis.length}
                  todasSelecionadas={dados.todasSelecionadas}
                  bloqueada={bloqueado || dados.carregando}
                  alterarSelecao={dados.alterarSelecao}
                  alterarTodas={dados.alterarTodas}
                />
                <Operacoes dados={operacoes} />
              </div>
              <ContaRecebimento
                quantidadeParcelas={dados.selecionadas.length}
                totalCentavos={dados.totalCentavos}
                enviando={dados.enviando}
                bloqueada={bloqueado || dados.carregando}
                erro={dados.erroEnvio}
                limparErro={dados.limparErroEnvio}
                enviar={dados.enviar}
              />
            </div>
          </>
        )}
      </main>
    </div>
  )
}
