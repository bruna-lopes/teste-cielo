import { useEffect, useState } from 'react'

type Status = 'ENVIANDO' | 'PENDENTE' | 'CONFIRMADA' | 'REJEITADA'
type Resumo = { id: string; protocolo: string | null; status: Status; beneficiarioId: string; convenioId: string }
type Evento = { id: number; ocorridoEm: string; tipo: string; detalhe: string }
type Detalhe = {
  id: string
  protocolo: string | null
  status: Status
  motivoRejeicao: string | null
  contaAtualizada: string | null
  eventos: Evento[]
}

const rotulos: Record<Status, string> = {
  ENVIANDO: 'Aguardando protocolo',
  PENDENTE: 'Pendente',
  CONFIRMADA: 'Confirmada',
  REJEITADA: 'Rejeitada',
}
const dataHora = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeStyle: 'medium' })

async function buscar<T>(caminho: string, signal: AbortSignal): Promise<T> {
  const resposta = await fetch(caminho, { signal, cache: 'no-store' })
  if (!resposta.ok) throw new Error('Não foi possível consultar as operações. Tentando novamente.')
  return resposta.json() as Promise<T>
}

export default function Operacoes({ mostrarLista, atualizacao }: { mostrarLista: boolean; atualizacao: number }) {
  const [lista, setLista] = useState<Resumo[] | null>(null)
  const [selecionada, setSelecionada] = useState<string | null>(null)
  const [detalhe, setDetalhe] = useState<Detalhe | null>(null)
  const [erro, setErro] = useState('')

  useEffect(() => {
    const abort = new AbortController()
    let timer: ReturnType<typeof setTimeout>
    async function atualizar() {
      try {
        const operacoes = await buscar<Resumo[]>('/api/portabilidades', abort.signal)
        const id = selecionada ?? operacoes[0]?.id
        const operacao = id ? await buscar<Detalhe>(`/api/portabilidades/${id}`, abort.signal) : null
        if (abort.signal.aborted) return
        setLista(operacoes)
        setDetalhe(operacao)
        setErro('')
      } catch {
        if (!abort.signal.aborted) setErro('Não foi possível atualizar as operações. Tentando novamente.')
      } finally {
        if (!abort.signal.aborted) timer = setTimeout(() => void atualizar(), 2500)
      }
    }
    void atualizar()
    return () => { abort.abort(); clearTimeout(timer) }
  }, [selecionada, atualizacao])

  return (
    <section className="card operacao" aria-labelledby="titulo-operacao">
      <h2 id="titulo-operacao">{mostrarLista ? 'Operações registradas' : 'Última operação'}</h2>
      {erro && <p className="mensagem-erro" role="status">{erro}</p>}
      {!lista && !erro && <p className="nota" role="status">Carregando operações…</p>}
      {lista?.length === 0 && <p className="nota">Nenhuma operação registrada.</p>}
      {mostrarLista && lista && lista.length > 0 && (
        <label className="escolha-operacao">Operação
          <select value={selecionada ?? lista[0].id} onChange={(event) => setSelecionada(event.target.value)}>
            {lista.map((operacao) => (
              <option key={operacao.id} value={operacao.id}>
                {operacao.beneficiarioId} · {operacao.convenioId} · {rotulos[operacao.status]} · {operacao.protocolo ?? operacao.id}
              </option>
            ))}
          </select>
        </label>
      )}
      {detalhe && (!selecionada || detalhe.id === selecionada) && (
        <>
          <div className="protocolo">
            {detalhe.protocolo && <span>Protocolo <strong>{detalhe.protocolo}</strong></span>}
            <span className={`status status-${detalhe.status.toLowerCase()}`} role="status">{rotulos[detalhe.status]}</span>
          </div>
          {detalhe.motivoRejeicao && <p className="mensagem-erro">{detalhe.motivoRejeicao}</p>}
          {detalhe.contaAtualizada && <p className="nota">Conta de recebimento atualizada: {detalhe.contaAtualizada}</p>}
          {detalhe.eventos.length > 0 && (
            <ol className="eventos" aria-label="Trilha de auditoria">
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
    </section>
  )
}
