import { useEffect, useState } from 'react'
import { consultarOperacao, listarOperacoes } from '../servico/portabilidade'
import type { DetalheOperacao, ResumoOperacao } from '../servico/portabilidade'

type OperacoesConsultadas = {
  lista: ResumoOperacao[]
  detalhe: DetalheOperacao | null
}

export function useOperacoes(token: string, atualizacao: number) {
  const [dados, setDados] = useState<OperacoesConsultadas | null>(null)
  const [selecionada, selecionar] = useState<string | null>(null)
  const [erro, setErro] = useState('')

  useEffect(() => {
    const abort = new AbortController()
    let timer: ReturnType<typeof setTimeout> | undefined

    async function atualizar() {
      try {
        const lista = await listarOperacoes(token, abort.signal)
        const operacao = lista.find(({ id }) => id === selecionada) ?? lista[0]
        const detalhe = operacao ? await consultarOperacao(token, operacao.id, abort.signal) : null
        if (abort.signal.aborted) return
        setDados({ lista, detalhe })
        setErro('')
      } catch {
        if (!abort.signal.aborted) setErro('Não foi possível atualizar as operações. Tentando novamente.')
      } finally {
        if (!abort.signal.aborted) timer = setTimeout(() => void atualizar(), 2500)
      }
    }

    void atualizar()
    return () => {
      abort.abort()
      clearTimeout(timer)
    }
  }, [token, selecionada, atualizacao])

  const lista = dados?.lista ?? null
  const idSelecionado = (lista?.find(({ id }) => id === selecionada) ?? lista?.[0])?.id
  const detalhe = dados?.detalhe?.id === idSelecionado ? (dados?.detalhe ?? null) : null
  return { lista, detalhe, idSelecionado, selecionar, erro }
}
