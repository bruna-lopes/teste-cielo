import { InicioDemonstracao } from './componentes/InicioDemonstracao/InicioDemonstracao'
import { Painel } from './componentes/Painel/Painel'
import { useSessao } from './hooks/useSessao'

export default function App() {
  const { estado, ocupado, erro, trocarBeneficiario, tentarNovamente } = useSessao()

  if (estado.modo === 'demo') {
    const { sessao } = estado

    return (
      <Painel
        key={sessao.beneficiarioId}
        sessao={sessao}
        trocarBeneficiario={trocarBeneficiario}
        trocando={ocupado}
        erroAcesso={erro}
      />
    )
  }

  return <InicioDemonstracao modo={estado.modo} tentarNovamente={tentarNovamente} />
}
