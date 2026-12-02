import { dataHora } from '../../formatacao'
import { useOperacoes } from '../../hooks/useOperacoes'
import type { StatusOperacao } from '../../servico/portabilidade'
import { CampoSelecao } from '../ui/Campo'
import { Cartao } from '../ui/Cartao'
import { Mensagem } from '../ui/Mensagem'
import { Status } from '../ui/Status'
import type { VarianteStatus } from '../ui/Status'
import estilos from './Operacoes.module.css'

const estados: Record<StatusOperacao, { rotulo: string; variante: VarianteStatus }> = {
  ENVIANDO: { rotulo: 'Aguardando protocolo', variante: 'pendente' },
  PENDENTE: { rotulo: 'Pendente', variante: 'pendente' },
  CONFIRMADA: { rotulo: 'Confirmada', variante: 'positivo' },
  REJEITADA: { rotulo: 'Rejeitada', variante: 'erro' },
}

type Props = {
  token: string
  mostrarLista?: boolean
  atualizacao: number
}

export function Operacoes({ token, mostrarLista, atualizacao }: Props) {
  const { lista, detalhe, idSelecionado, selecionar, erro } = useOperacoes(token, atualizacao)

  return (
    <Cartao titulo={mostrarLista ? 'Operações registradas' : 'Última operação'}>
      {erro && <Mensagem variante="erro" role="status">{erro}</Mensagem>}
      {!lista && !erro && <Mensagem role="status">Carregando operações…</Mensagem>}
      {lista?.length === 0 && <Mensagem>Nenhuma operação registrada.</Mensagem>}
      {mostrarLista && !!lista?.length && (
        <div className={estilos.escolha}>
          <CampoSelecao rotulo="Operação" compacto value={idSelecionado}
            onChange={(event) => selecionar(event.target.value)}>
            {lista.map((operacao) => (
              <option key={operacao.id} value={operacao.id}>
                {operacao.beneficiarioId} · {operacao.convenioId} · {estados[operacao.status].rotulo} · {operacao.protocolo ?? operacao.id}
              </option>
            ))}
          </CampoSelecao>
        </div>
      )}
      {detalhe && (
        <>
          <div className={estilos.protocolo}>
            {detalhe.protocolo && <span>Protocolo <strong>{detalhe.protocolo}</strong></span>}
            <Status variante={estados[detalhe.status].variante} role="status">{estados[detalhe.status].rotulo}</Status>
          </div>
          {detalhe.motivoRejeicao && <Mensagem variante="erro">{detalhe.motivoRejeicao}</Mensagem>}
          {detalhe.contaAtualizada && <Mensagem>Conta de recebimento atualizada: {detalhe.contaAtualizada}</Mensagem>}
          {detalhe.eventos.length > 0 && (
            <ol className={estilos.eventos} aria-label="Trilha de auditoria">
              {detalhe.eventos.map((evento) => (
                <li key={evento.id}>
                  <time dateTime={evento.ocorridoEm}>{dataHora.format(new Date(evento.ocorridoEm))}</time>
                  <span>{evento.detalhe}</span>
                </li>
              ))}
            </ol>
          )}
        </>
      )}
    </Cartao>
  )
}
