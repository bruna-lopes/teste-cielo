import { useEffect, useState } from 'react'
import { consultarDemonstracao } from '../servico/sessao'
import type { Sessao } from '../servico/sessao'

type EstadoSessao =
  | { modo: 'carregando' }
  | { modo: 'indisponivel' }
  | { modo: 'sem-demonstracao' }
  | { modo: 'demo'; sessao: Sessao }

export function useSessao() {
  const [estado, setEstado] = useState<EstadoSessao>({ modo: 'carregando' })
  const [tentativa, setTentativa] = useState(0)
  const [ocupado, setOcupado] = useState(false)
  const [erro, setErro] = useState('')

  useEffect(() => {
    const abort = new AbortController()
    async function iniciar() {
      try {
        const sessao = await consultarDemonstracao('BEN-001', abort.signal)
        if (abort.signal.aborted) return
        setEstado(sessao ? { modo: 'demo', sessao } : { modo: 'sem-demonstracao' })
      } catch {
        if (!abort.signal.aborted) setEstado({ modo: 'indisponivel' })
      }
    }
    void iniciar()
    return () => abort.abort()
  }, [tentativa])

  async function trocarBeneficiario(beneficiarioId: string) {
    setOcupado(true)
    setErro('')
    try {
      const sessao = await consultarDemonstracao(beneficiarioId)
      if (!sessao) throw new Error('Beneficiário de demonstração indisponível.')
      setEstado({ modo: 'demo', sessao })
    } catch {
      setErro('Não foi possível trocar o beneficiário. Tente novamente.')
    } finally {
      setOcupado(false)
    }
  }

  function tentarNovamente() {
    setEstado({ modo: 'carregando' })
    setTentativa((valor) => valor + 1)
  }

  return { estado, ocupado, erro, trocarBeneficiario, tentarNovamente }
}
