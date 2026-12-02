import { useEffect, useState } from 'react'
import { mensagemDaFalha } from '../servico/http'
import { autenticar, consultarDemonstracao } from '../servico/sessao'
import type { Sessao } from '../servico/sessao'

type EstadoSessao =
  | { modo: 'carregando' }
  | { modo: 'indisponivel' }
  | { modo: 'protegido' }
  | { modo: 'autenticado'; sessao: Sessao }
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
        setEstado(sessao ? { modo: 'demo', sessao } : { modo: 'protegido' })
      } catch {
        if (!abort.signal.aborted) setEstado({ modo: 'indisponivel' })
      }
    }
    void iniciar()
    return () => abort.abort()
  }, [tentativa])

  async function entrar(token: string) {
    setOcupado(true)
    setErro('')
    try {
      const sessao = await autenticar(token)
      setEstado({ modo: 'autenticado', sessao })
    } catch (falha) {
      setErro(mensagemDaFalha(falha, 'Não foi possível acessar a API.'))
    } finally {
      setOcupado(false)
    }
  }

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

  function sair() {
    setEstado({ modo: 'protegido' })
  }

  function tentarNovamente() {
    setEstado({ modo: 'carregando' })
    setTentativa((valor) => valor + 1)
  }

  return { estado, ocupado, erro, entrar, trocarBeneficiario, sair, tentarNovamente }
}
