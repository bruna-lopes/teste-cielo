import { useRef, useState } from 'react'
import type { FormEvent } from 'react'
import Operacoes from './Operacoes'
import './App.css'

type Parcela = {
  parcelaId: string
  convenioId: string
  valor: number
  dataDesconto: string
  status: 'ABERTA' | 'EM_PORTABILIDADE' | 'PORTADA'
}
type Recibo = { protocolo: string; status: 'PENDENTE' }
const rotulosParcelas = { ABERTA: 'Aberta', EM_PORTABILIDADE: 'Em portabilidade', PORTADA: 'Portada' }

const moeda = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' })
const dataDesconto = new Intl.DateTimeFormat('pt-BR', { timeZone: 'UTC' })

async function chamarApi<T>(url: string, options?: RequestInit): Promise<T> {
  const resposta = await fetch(url, options)
  if (!resposta.ok) {
    if (resposta.status === 403) throw new Error('Registre a autorização deste beneficiário para o convênio selecionado.')
    if (resposta.status === 404) throw new Error('Beneficiário ou convênio não encontrado. Para testar o Convênio A, use BEN-001 ou BEN-002.')
    if (resposta.status === 400) throw new Error('Confira os dados do formulário.')
    if (resposta.status === 409) throw new Error('A solicitação conflita com outra operação. Confira as parcelas e o histórico.')
    if (resposta.status === 422) throw new Error('Uma ou mais parcelas não estão elegíveis. Atualize a agenda.')
    if (resposta.status === 504) throw new Error('A Central não respondeu a tempo. Reenvie sem alterar os dados para recuperar o protocolo.')
    throw new Error('Não foi possível acessar a Central. Tente novamente.')
  }
  return resposta.json() as Promise<T>
}

function App() {
  const [aba, setAba] = useState<'nova' | 'historico'>('nova')
  const [beneficiario, setBeneficiario] = useState('BEN-001')
  const [convenio, setConvenio] = useState('CONV-A')
  const [consentimento, setConsentimento] = useState(false)
  const [autorizacao, setAutorizacao] = useState<string | null>(null)
  const [agenda, setAgenda] = useState<Parcela[] | null>(null)
  const [carregando, setCarregando] = useState(false)
  const [erro, setErro] = useState('')
  const [selecionadas, setSelecionadas] = useState<string[]>([])
  const chavesEnvio = useRef(new Map<string, string>())
  const [enviando, setEnviando] = useState(false)
  const [erroEnvio, setErroEnvio] = useState('')
  const [atualizacaoOperacoes, setAtualizacaoOperacoes] = useState(0)
  const parcelas = agenda ?? []
  const elegiveis = parcelas.filter((parcela) => parcela.status === 'ABERTA').map((parcela) => parcela.parcelaId)
  const total = parcelas.reduce(
    (soma, parcela) => soma + (selecionadas.includes(parcela.parcelaId) ? Math.round(parcela.valor * 100) : 0),
    0,
  )
  const todasSelecionadas = elegiveis.length > 0 && selecionadas.length === elegiveis.length

  function limparAgenda() {
    setAgenda(null)
    setSelecionadas([])
    setErroEnvio('')
    setErro('')
  }

  async function carregarAgenda(registrar: boolean) {
    if (carregando || (registrar && !consentimento)) return
    const beneficiarioId = beneficiario.trim()
    if (!beneficiarioId) {
      setErro('Informe o identificador do beneficiário.')
      return
    }
    limparAgenda()
    setCarregando(true)
    try {
      if (registrar) {
        const resultado = await chamarApi<{ id: string }>('/api/autorizacoes', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ beneficiarioId, convenioId: convenio }),
        })
        setAutorizacao(resultado.id)
        setConsentimento(false)
      }
      setAgenda(await chamarApi<Parcela[]>(
        `/api/beneficiarios/${encodeURIComponent(beneficiarioId)}/agenda?${new URLSearchParams({ convenioId: convenio })}`,
      ))
    } catch (falha) {
      setErro(falha instanceof Error && !(falha instanceof TypeError)
        ? falha.message
        : 'Não foi possível acessar a API. Verifique se o backend está em execução.')
    } finally {
      setCarregando(false)
    }
  }

  function alternarParcela(id: string) {
    setErroEnvio('')
    setSelecionadas((atuais) =>
      atuais.includes(id) ? atuais.filter((parcela) => parcela !== id) : [...atuais, id],
    )
  }

  async function enviarPortabilidade(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (enviando || selecionadas.length === 0) return
    const dados = new FormData(event.currentTarget)
    const corpo = JSON.stringify({
      beneficiarioId: beneficiario.trim(),
      convenioId: convenio,
      parcelas: [...selecionadas].sort(),
      credorCessionario: 'CREDOR-DEMO',
      contaRecebimento: {
        banco: String(dados.get('banco')),
        agencia: String(dados.get('agencia')).trim(),
        conta: String(dados.get('conta')).trim(),
      },
    })
    const chave = chavesEnvio.current.get(corpo) ?? crypto.randomUUID()
    chavesEnvio.current.set(corpo, chave)
    setErroEnvio('')
    setEnviando(true)
    try {
      await chamarApi<Recibo>('/api/portabilidades', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'Idempotency-Key': chave },
        body: corpo,
      })
    } catch (falha) {
      setErroEnvio(falha instanceof Error && !(falha instanceof TypeError)
        ? falha.message
        : 'Não foi possível confirmar o recebimento. Reenvie sem alterar os dados.')
    } finally {
      setEnviando(false)
      setAtualizacaoOperacoes((atual) => atual + 1)
    }
  }

  return (
    <div className="layout">
      <aside className="sidebar">
        <div className="marca">Portabilidade</div>
        <nav aria-label="Navegação principal">
          <button type="button" aria-current={aba === 'nova' ? 'page' : undefined} onClick={() => setAba('nova')}>
            <span aria-hidden="true">＋</span> Nova operação
          </button>
          <button type="button" aria-current={aba === 'historico' ? 'page' : undefined} onClick={() => setAba('historico')}>
            <span aria-hidden="true">☷</span> Histórico
          </button>
        </nav>
      </aside>

      <main>
        <header className="page-header">
          <h1>{aba === 'nova' ? 'Nova portabilidade' : 'Histórico'}</h1>
          <span className="demo">Dados de demonstração</span>
        </header>

        {aba === 'historico' ? <Operacoes mostrarLista atualizacao={atualizacaoOperacoes} /> : (
          <>
            <section className="card consentimento" aria-labelledby="titulo-autorizacao">
              <h2 id="titulo-autorizacao">Autorização do beneficiário</h2>
              <form onSubmit={(event) => { event.preventDefault(); void carregarAgenda(true) }}>
                <fieldset disabled={carregando || enviando}>
                  <div className="campos-autorizacao">
                    <label>Beneficiário
                      <input value={beneficiario} list="beneficiarios-demo" required
                        onChange={(event) => { setBeneficiario(event.target.value); setAutorizacao(null); setConsentimento(false); limparAgenda() }} />
                    </label>
                    <datalist id="beneficiarios-demo">
                      <option value="BEN-001" />
                      <option value="BEN-002" />
                    </datalist>
                    <label>Convênio
                      <select value={convenio}
                        onChange={(event) => { setConvenio(event.target.value); setAutorizacao(null); setConsentimento(false); limparAgenda() }}>
                        <option value="CONV-A">Convênio A</option>
                        <option value="CONV-B">Convênio B</option>
                      </select>
                    </label>
                  </div>
                  <label className="opt-in">
                    <input type="checkbox" checked={consentimento} onChange={(event) => setConsentimento(event.target.checked)} />
                    O beneficiário autorizou a consulta da agenda deste convênio.
                  </label>
                  <div className="acoes-autorizacao">
                    <button className="primario" type="submit" disabled={!consentimento}>Registrar autorização</button>
                    <button className="secundario" type="button" onClick={() => void carregarAgenda(false)}>Consultar agenda</button>
                  </div>
                </fieldset>
              </form>
              {carregando && <p className="nota" role="status">Aguardando resposta da Central…</p>}
              {erro && <p className="mensagem-erro" role="alert">{erro}</p>}
              {(autorizacao || agenda) && <p className="autorizacao-confirmada" role="status">
                <span className="status aberta">Autorização registrada</span>
                {autorizacao && <span className="nota">ID {autorizacao}</span>}
              </p>}
            </section>

            <div className="workspace">
              <div className="coluna-agenda">
                <section className="card agenda" aria-labelledby="titulo-agenda">
                  <h2 id="titulo-agenda">Agenda de descontos</h2>
                  {parcelas.length === 0 ? <p className="nota">{agenda
                    ? 'Nenhuma parcela encontrada para este convênio.'
                    : 'Consulte a agenda de um beneficiário autorizado para ver as parcelas.'}</p> : (
                  <div className="tabela-scroll" tabIndex={0} aria-labelledby="titulo-agenda" role="region">
                    <table>
                      <thead>
                        <tr>
                          <th scope="col">
                            <input type="checkbox" aria-label="Selecionar todas as parcelas elegíveis"
                              checked={todasSelecionadas}
                              disabled={enviando || elegiveis.length === 0}
                              ref={(input) => { if (input) input.indeterminate = selecionadas.length > 0 && !todasSelecionadas }}
                              onChange={() => { setSelecionadas(todasSelecionadas ? [] : elegiveis); setErroEnvio('') }} />
                          </th>
                          <th scope="col">Parcela</th>
                          <th scope="col">Convênio</th>
                          <th scope="col">Data do desconto</th>
                          <th scope="col" className="valor">Valor</th>
                          <th scope="col">Status</th>
                        </tr>
                      </thead>
                      <tbody>
                        {parcelas.map((parcela) => (
                          <tr key={parcela.parcelaId} className={parcela.status === 'ABERTA' ? undefined : 'indisponivel'}>
                            <td><input type="checkbox" aria-label={`Selecionar parcela ${parcela.parcelaId}`}
                              checked={selecionadas.includes(parcela.parcelaId)} disabled={enviando || parcela.status !== 'ABERTA'}
                              onChange={() => alternarParcela(parcela.parcelaId)} /></td>
                            <th scope="row">{parcela.parcelaId}</th>
                            <td>{parcela.convenioId}</td>
                            <td>{dataDesconto.format(new Date(parcela.dataDesconto))}</td>
                            <td className="valor">{moeda.format(parcela.valor)}</td>
                            <td><span className={`status ${parcela.status === 'ABERTA' ? 'aberta' : 'portada'}`}>{rotulosParcelas[parcela.status]}</span></td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>)}
                </section>
                <Operacoes mostrarLista={false} atualizacao={atualizacaoOperacoes} />
              </div>

              <section className="card conta" aria-labelledby="titulo-conta">
                <h2 id="titulo-conta">Conta de recebimento</h2>
                <form onSubmit={(event) => void enviarPortabilidade(event)} onChange={() => setErroEnvio('')}>
                  <fieldset disabled={enviando}>
                    <label htmlFor="banco">Banco</label>
                    <select id="banco" name="banco" defaultValue="001" required>
                      <option value="001">001 — Banco do Brasil</option>
                      <option value="104">104 — Caixa Econômica Federal</option>
                      <option value="341">341 — Itaú</option>
                    </select>
                    <div className="campos">
                      <div><label htmlFor="agencia">Agência</label><input id="agencia" name="agencia" placeholder="1234" required /></div>
                      <div><label htmlFor="conta">Conta</label><input id="conta" name="conta" placeholder="56789-0" required /></div>
                    </div>
                    <div className="resumo" aria-live="polite">
                      <span>{selecionadas.length === 1 ? '1 parcela selecionada' : `${selecionadas.length} parcelas selecionadas`}</span>
                      <strong>{moeda.format(total / 100)}</strong>
                    </div>
                    <button className="primario" disabled={selecionadas.length === 0}>
                      {enviando ? 'Enviando…' : 'Solicitar portabilidade'}
                    </button>
                  </fieldset>
                  {erroEnvio && <p className="mensagem-erro" role="alert">{erroEnvio}</p>}
                </form>
              </section>
            </div>
          </>
        )}
      </main>
    </div>
  )
}

export default App
