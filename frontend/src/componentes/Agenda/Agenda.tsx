import { useId } from 'react'
import { dataParcela, moeda } from '../../formatacao'
import type { Parcela } from '../../servico/agenda'
import { Cartao } from '../ui/Cartao'
import { Checkbox } from '../ui/Checkbox'
import { Mensagem } from '../ui/Mensagem'
import { Status } from '../ui/Status'
import estilos from './Agenda.module.css'

const rotulosParcelas = {
  ABERTA: 'Aberta',
  EM_PORTABILIDADE: 'Em portabilidade',
  PORTADA: 'Portada',
}

type Props = {
  parcelas: Parcela[] | null
  selecionadas: string[]
  totalElegiveis: number
  todasSelecionadas: boolean
  bloqueada: boolean
  alterarSelecao: (id: string) => void
  alterarTodas: () => void
}

export function Agenda({ parcelas, selecionadas, totalElegiveis, todasSelecionadas, bloqueada, alterarSelecao, alterarTodas }: Props) {
  const tituloId = useId()

  return (
    <Cartao titulo="Agenda de descontos" tituloId={tituloId}>
      {parcelas?.length ? (
        <div className={estilos.tabelaScroll} tabIndex={0} aria-labelledby={tituloId} role="region">
          <table className={estilos.tabela}>
            <thead>
              <tr>
                <th scope="col">
                  <Checkbox
                    aria-label="Selecionar todas as parcelas elegíveis"
                    checked={todasSelecionadas}
                    disabled={bloqueada || totalElegiveis === 0}
                    indeterminado={selecionadas.length > 0 && !todasSelecionadas}
                    onChange={alterarTodas}
                  />
                </th>
                <th scope="col">Parcela</th>
                <th scope="col">Convênio</th>
                <th scope="col">Data do desconto</th>
                <th scope="col" className={estilos.valor}>Valor</th>
                <th scope="col">Status</th>
              </tr>
            </thead>
            <tbody>
              {parcelas.map((parcela) => {
                const aberta = parcela.status === 'ABERTA'
                return (
                  <tr key={parcela.parcelaId} className={aberta ? undefined : estilos.indisponivel}>
                    <td>
                      <Checkbox
                        aria-label={`Selecionar parcela ${parcela.parcelaId}`}
                        checked={selecionadas.includes(parcela.parcelaId)}
                        disabled={bloqueada || !aberta}
                        onChange={() => alterarSelecao(parcela.parcelaId)}
                      />
                    </td>
                    <th scope="row">{parcela.parcelaId}</th>
                    <td>{parcela.convenioId}</td>
                    <td>{dataParcela.format(new Date(parcela.dataDesconto))}</td>
                    <td className={estilos.valor}>{moeda.format(parcela.valor)}</td>
                    <td><Status variante={aberta ? 'positivo' : 'neutro'}>{rotulosParcelas[parcela.status]}</Status></td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      ) : (
        <Mensagem>
          {parcelas
            ? 'Nenhuma parcela encontrada para este convênio.'
            : 'Consulte a agenda de um beneficiário autorizado para ver as parcelas.'}
        </Mensagem>
      )}
    </Cartao>
  )
}
