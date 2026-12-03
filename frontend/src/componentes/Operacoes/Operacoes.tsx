import { dataHora } from '../../formatacao'
import type { useOperacoes } from '../../hooks/useOperacoes'
import type { StatusOperacao } from '../../servico/portabilidade'
import { Botao } from '../ui/Botao'
import { CampoSelecao } from '../ui/Campo'
import { Cartao } from '../ui/Cartao'
import { Mensagem } from '../ui/Mensagem'
import { Status } from '../ui/Status'
import type { VarianteStatus } from '../ui/Status'
import estilos from './Operacoes.module.css'

const estados: Record<StatusOperacao, { rotulo: string; variante: VarianteStatus }> = {
  ENVIANDO: { rotulo: 'Aguardando protocolo', variante: 'pendente' },
  PENDENTE: { rotulo: 'Pendente', variante: 'pendente' },
  EM_RECONCILIACAO: { rotulo: 'Em reconciliação', variante: 'pendente' },
  CONFIRMADA: { rotulo: 'Confirmada', variante: 'positivo' },
  REJEITADA: { rotulo: 'Rejeitada', variante: 'erro' },
}

type Props = {
  mostrarLista?: boolean
  dados: ReturnType<typeof useOperacoes>
}

export function Operacoes({ mostrarLista, dados }: Props) {
  const { lista, detalhe, idSelecionado, selecionar, erro, numeroPagina, temProxima, irParaAnterior, irParaProxima } = dados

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
      {mostrarLista && (numeroPagina > 1 || temProxima) && (
        <nav className={estilos.paginacao} aria-label="Páginas do histórico">
          <Botao variante="secundario" disabled={numeroPagina === 1} onClick={irParaAnterior}>Anterior</Botao>
          <span aria-live="polite">Página {numeroPagina}</span>
          <Botao variante="secundario" disabled={!temProxima} onClick={irParaProxima}>Próxima</Botao>
        </nav>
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
