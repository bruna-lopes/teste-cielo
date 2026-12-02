import { useRef, useState } from 'react'
import { consultarAgenda, registrarAutorizacao } from '../servico/agenda'
import type { Parcela } from '../servico/agenda'
import { mensagemDaFalha } from '../servico/http'
import { solicitarPortabilidade } from '../servico/portabilidade'
import type { ContaBancaria, PedidoPortabilidade } from '../servico/portabilidade'
import type { Sessao } from '../servico/sessao'

export function usePortabilidade({ beneficiarioId, token }: Sessao) {
  const [convenio, setConvenio] = useState('CONV-A')
  const [consentimento, setConsentimento] = useState(false)
  const [autorizacao, setAutorizacao] = useState<string | null>(null)
  const [agenda, setAgenda] = useState<Parcela[] | null>(null)
  const [carregando, setCarregando] = useState(false)
  const [erroAgenda, setErroAgenda] = useState('')
  const [selecionadas, setSelecionadas] = useState<string[]>([])
  const [enviando, setEnviando] = useState(false)
  const [erroEnvio, setErroEnvio] = useState('')
  const [atualizacaoOperacoes, setAtualizacaoOperacoes] = useState(0)
  const chavesEnvio = useRef(new Map<string, string>())

  const elegiveis = (agenda ?? []).filter((parcela) => parcela.status === 'ABERTA').map((parcela) => parcela.parcelaId)
  const todasSelecionadas = elegiveis.length > 0 && selecionadas.length === elegiveis.length
  const totalCentavos = (agenda ?? []).reduce(
    (soma, parcela) => soma + (selecionadas.includes(parcela.parcelaId) ? Math.round(parcela.valor * 100) : 0),
    0,
  )

  function limparAgenda() {
    setAgenda(null)
    setSelecionadas([])
    setErroEnvio('')
    setErroAgenda('')
  }

  function trocarConvenio(valor: string) {
    setConvenio(valor)
    setAutorizacao(null)
    setConsentimento(false)
    limparAgenda()
  }

  async function carregarAgenda(registrar: boolean) {
    if (carregando || (registrar && !consentimento)) return

    const identificacao = { beneficiarioId, convenioId: convenio }
    limparAgenda()
    setCarregando(true)
    try {
      if (registrar) {
        const resultado = await registrarAutorizacao(token, identificacao)
        setAutorizacao(resultado.id)
        setConsentimento(false)
      }
      setAgenda(await consultarAgenda(token, identificacao))
    } catch (falha) {
      setErroAgenda(mensagemDaFalha(falha, 'Não foi possível acessar a API. Verifique se o backend está em execução.'))
    } finally {
      setCarregando(false)
    }
  }

  function alterarSelecao(id: string) {
    setErroEnvio('')
    setSelecionadas((atuais) => atuais.includes(id) ? atuais.filter((parcela) => parcela !== id) : [...atuais, id])
  }

  function alterarTodas() {
    setErroEnvio('')
    setSelecionadas(todasSelecionadas ? [] : elegiveis)
  }

  async function enviar(contaRecebimento: ContaBancaria) {
    if (enviando || selecionadas.length === 0) return

    const pedido: PedidoPortabilidade = {
      beneficiarioId,
      convenioId: convenio,
      parcelas: [...selecionadas].sort(),
      credorCessionario: 'CREDOR-DEMO',
      contaRecebimento,
    }
    const corpo = JSON.stringify(pedido)
    const chave = chavesEnvio.current.get(corpo) ?? crypto.randomUUID()
    chavesEnvio.current.set(corpo, chave)
    setErroEnvio('')
    setEnviando(true)
    try {
      await solicitarPortabilidade(token, pedido, chave)
    } catch (falha) {
      setErroEnvio(mensagemDaFalha(falha, 'Não foi possível confirmar o recebimento. Confira o histórico antes de reenviar.'))
    } finally {
      setEnviando(false)
      setAtualizacaoOperacoes((atual) => atual + 1)
    }
  }

  return {
    convenio, trocarConvenio, consentimento, setConsentimento, autorizacao, agenda, carregando, erroAgenda, carregarAgenda,
    selecionadas, elegiveis, todasSelecionadas, alterarSelecao, alterarTodas, totalCentavos,
    enviando, erroEnvio, limparErroEnvio: () => setErroEnvio(''), enviar, atualizacaoOperacoes,
  }
}
