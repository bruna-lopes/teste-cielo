import { useEffect, useRef, useState } from 'react'
import { consultarOperacao, listarOperacoes } from '../servico/portabilidade'
import type { DetalheOperacao, PaginaOperacoes, StatusOperacao } from '../servico/portabilidade'

const INTERVALO_EM_ANDAMENTO = 2500
const INTERVALO_SEM_OPERACOES_EM_ANDAMENTO = 30000
const TAMANHO_HISTORICO = 10

type Opcoes = {
  atualizacao: number
  convenio: string
  mostrarHistorico?: boolean
  aoMudarAgenda?: () => void
}

function estadoFinal(status: StatusOperacao) {
  return status === 'CONFIRMADA' || status === 'REJEITADA'
}

export function useOperacoes(token: string, { atualizacao, convenio, mostrarHistorico, aoMudarAgenda }: Opcoes) {
  const [cursores, setCursores] = useState<string[]>([])
  const [selecionada, selecionar] = useState<string | null>(null)
  const [resultado, setResultado] = useState<{ token: string; limite: number; cursor: string | null; pagina: PaginaOperacoes } | null>(null)
  const [detalhe, setDetalhe] = useState<DetalheOperacao | null>(null)
  const [erro, setErro] = useState('')
  const ultimoDetalhe = useRef<{ token: string; dados: DetalheOperacao } | null>(null)
  const versaoObservada = useRef<{ token: string; convenio: string; versao: number } | null>(null)
  const limite = mostrarHistorico ? TAMANHO_HISTORICO : 1
  const cursor = mostrarHistorico ? cursores.at(-1) ?? null : null

  useEffect(() => {
    const abort = new AbortController()
    let timer: ReturnType<typeof setTimeout> | undefined
    let intervalo = INTERVALO_EM_ANDAMENTO

    async function atualizar() {
      try {
        const pagina = await listarOperacoes(token, limite, convenio, cursor, abort.signal)
        if (abort.signal.aborted) return
        intervalo = pagina.emAndamento ? INTERVALO_EM_ANDAMENTO : INTERVALO_SEM_OPERACOES_EM_ANDAMENTO
        setResultado({ token, limite, cursor, pagina })

        const anterior = versaoObservada.current
        const mesmaAgenda = anterior?.token === token && anterior.convenio === convenio
        if (pagina.versaoAgenda !== (mesmaAgenda ? anterior.versao : 0)) aoMudarAgenda?.()
        versaoObservada.current = { token, convenio, versao: pagina.versaoAgenda }

        const operacao = pagina.operacoes.find(({ id }) => id === selecionada) ?? pagina.operacoes[0]
        const salvo = ultimoDetalhe.current
        if (!operacao) {
          setDetalhe(null)
        } else if (estadoFinal(operacao.status) && salvo?.token === token && salvo.dados.id === operacao.id
            && salvo.dados.status === operacao.status) {
          setDetalhe(salvo.dados)
        } else {
          const dados = await consultarOperacao(token, operacao.id, abort.signal)
          if (abort.signal.aborted) return
          if (operacao.convenioId === convenio && dados.status !== operacao.status
              && (salvo?.dados.id !== dados.id || salvo.dados.status !== dados.status)) aoMudarAgenda?.()
          ultimoDetalhe.current = { token, dados }
          setDetalhe(dados)
        }
        setErro('')
      } catch {
        if (!abort.signal.aborted) setErro('Não foi possível atualizar as operações. Tentando novamente.')
      } finally {
        if (!abort.signal.aborted) timer = setTimeout(() => void atualizar(), intervalo)
      }
    }

    void atualizar()
    return () => {
      abort.abort()
      clearTimeout(timer)
    }
  }, [token, convenio, cursor, limite, selecionada, atualizacao, aoMudarAgenda])

  const pagina = resultado?.token === token && resultado.limite === limite && resultado.cursor === cursor
    ? resultado.pagina : null
  const lista = pagina?.operacoes ?? null
  const idSelecionado = (lista?.find(({ id }) => id === selecionada) ?? lista?.[0])?.id

  function irParaProxima() {
    if (!pagina?.proximoCursor) return
    setCursores([...cursores, pagina.proximoCursor])
    selecionar(null)
  }

  function irParaAnterior() {
    setCursores(cursores.slice(0, -1))
    selecionar(null)
  }

  function irParaPrimeira() {
    setCursores([])
    selecionar(null)
  }

  return {
    lista, detalhe: detalhe?.id === idSelecionado ? detalhe : null, idSelecionado, selecionar, erro,
    numeroPagina: cursores.length + 1, temProxima: !!pagina?.proximoCursor, irParaProxima, irParaAnterior, irParaPrimeira,
  }
}
