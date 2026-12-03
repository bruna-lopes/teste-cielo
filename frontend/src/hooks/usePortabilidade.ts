import { useCallback, useEffect, useRef, useState } from 'react'
import { consultarAgenda, registrarAutorizacao } from '../servico/agenda'
import type { Parcela } from '../servico/agenda'
import { mensagemDaFalha } from '../servico/http'
import { consultarOperacao, solicitarPortabilidade } from '../servico/portabilidade'
import type { ContaBancaria, PedidoPortabilidade } from '../servico/portabilidade'
import type { Sessao } from '../servico/sessao'

export function usePortabilidade({ beneficiarioId, token }: Sessao) {
  const [convenio, setConvenio] = useState('CONV-A')
  const [consentimento, setConsentimento] = useState(false)
  const [autorizacao, setAutorizacao] = useState<string | null>(null)
  const [agendaConsultada, setAgendaConsultada] = useState<Parcela[] | null>(null)
  const [versaoAgenda, setVersaoAgenda] = useState(0)
  const [versaoConsultada, setVersaoConsultada] = useState(0)
  const [carregando, setCarregando] = useState(false)
  const [erroAgenda, setErroAgenda] = useState('')
  const [selecao, setSelecionadas] = useState<string[]>([])
  const [enviando, setEnviando] = useState(false)
  const [erroEnvio, setErroEnvio] = useState('')
  const [atualizacaoOperacoes, setAtualizacaoOperacoes] = useState(0)
  const chavesDasTentativas = useRef(new Map<string, string>())
  const envioEmAndamento = useRef(false)
  const versaoAtual = useRef(0)

  const agenda = versaoConsultada === versaoAgenda ? agendaConsultada : null
  const temAgendaConsultada = agendaConsultada !== null
  const selecionadas = agenda ? selecao : []
  const elegiveis = (agenda ?? []).filter((parcela) => parcela.status === 'ABERTA').map((parcela) => parcela.parcelaId)
  const todasSelecionadas = elegiveis.length > 0 && selecionadas.length === elegiveis.length
  const totalCentavos = (agenda ?? []).reduce(
    (soma, parcela) => soma + (selecionadas.includes(parcela.parcelaId) ? Math.round(parcela.valor * 100) : 0),
    0,
  )

  const aplicarAgenda = useCallback((parcelas: Parcela[], versao: number) => {
    setAgendaConsultada(parcelas)
    setVersaoConsultada(versao)
    if (versao !== versaoAtual.current) return
    const abertas = new Set(parcelas.filter((parcela) => parcela.status === 'ABERTA').map((parcela) => parcela.parcelaId))
    setSelecionadas((atuais) => atuais.filter((id) => abertas.has(id)))
  }, [])

  const invalidarAgenda = useCallback(() => {
    versaoAtual.current += 1
    setVersaoAgenda(versaoAtual.current)
  }, [])

  useEffect(() => {
    if (!temAgendaConsultada || versaoConsultada === versaoAgenda || enviando || carregando) return

    const abort = new AbortController()
    const identificacao = { beneficiarioId, convenioId: convenio }
    let timer: ReturnType<typeof setTimeout> | undefined

    async function atualizar() {
      try {
        const parcelas = await consultarAgenda(token, identificacao, abort.signal)
        if (abort.signal.aborted || versaoAtual.current !== versaoAgenda) return
        aplicarAgenda(parcelas, versaoAgenda)
        setErroAgenda('')
      } catch (falha) {
        if (abort.signal.aborted || versaoAtual.current !== versaoAgenda) return
        setErroAgenda(mensagemDaFalha(falha, 'Não foi possível atualizar a agenda. Tentando novamente.'))
        timer = setTimeout(() => void atualizar(), 2500)
      }
    }

    void atualizar()
    return () => {
      abort.abort()
      clearTimeout(timer)
    }
  }, [aplicarAgenda, beneficiarioId, carregando, convenio, enviando, temAgendaConsultada, token, versaoAgenda, versaoConsultada])

  function limparAgenda() {
    setAgendaConsultada(null)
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
    if (carregando || envioEmAndamento.current || (registrar && !consentimento)) return

    const identificacao = { beneficiarioId, convenioId: convenio }
    setErroAgenda('')
    setErroEnvio('')
    setCarregando(true)
    try {
      if (registrar) {
        const resultado = await registrarAutorizacao(token, identificacao)
        setAutorizacao(resultado.id)
        setConsentimento(false)
      }
      aplicarAgenda(await consultarAgenda(token, identificacao), versaoAgenda)
    } catch (falha) {
      setAgendaConsultada(null)
      setErroAgenda(mensagemDaFalha(falha, 'Não foi possível acessar a API. Verifique se o backend está em execução.'))
    } finally {
      setCarregando(false)
    }
  }

  function alterarSelecao(id: string) {
    if (!elegiveis.includes(id)) return
    setErroEnvio('')
    setSelecionadas((atuais) => atuais.includes(id) ? atuais.filter((parcela) => parcela !== id) : [...atuais, id])
  }

  function alterarTodas() {
    if (elegiveis.length === 0) return
    setErroEnvio('')
    setSelecionadas(todasSelecionadas ? [] : elegiveis)
  }

  async function enviar(contaRecebimento: ContaBancaria) {
    if (carregando || envioEmAndamento.current || versaoConsultada !== versaoAtual.current || selecionadas.length === 0) return

    const identificacao = { beneficiarioId, convenioId: convenio }
    const pedido: PedidoPortabilidade = {
      ...identificacao,
      parcelas: [...selecionadas].sort(),
      credorCessionario: 'CREDOR-DEMO',
      contaRecebimento,
    }
    const corpo = JSON.stringify(pedido)
    envioEmAndamento.current = true
    setErroEnvio('')
    setEnviando(true)
    try {
      let chave = chavesDasTentativas.current.get(corpo)
      if (chave) {
        // Uma consulta sem resultado preserva a chave para recuperar o envio anterior.
        const operacao = await consultarOperacao(token, chave).catch(() => null)
        if (operacao?.status === 'REJEITADA') chave = undefined
      }
      chave ??= crypto.randomUUID()
      chavesDasTentativas.current.set(corpo, chave)
      await solicitarPortabilidade(token, pedido, chave)
    } catch (falha) {
      setErroEnvio(mensagemDaFalha(falha, 'Não foi possível confirmar o recebimento. Confira o histórico antes de reenviar.'))
    } finally {
      setAtualizacaoOperacoes((atual) => atual + 1)
      invalidarAgenda()
      envioEmAndamento.current = false
      setEnviando(false)
    }
  }

  return {
    convenio, trocarConvenio, consentimento, setConsentimento, autorizacao, agenda, carregando, erroAgenda, carregarAgenda,
    selecionadas, elegiveis, todasSelecionadas, alterarSelecao, alterarTodas, totalCentavos,
    enviando, erroEnvio, limparErroEnvio: () => setErroEnvio(''), enviar, atualizacaoOperacoes, invalidarAgenda,
  }
}
