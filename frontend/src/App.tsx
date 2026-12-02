import { Acesso } from './componentes/Acesso/Acesso'
import { Painel } from './componentes/Painel/Painel'
import { useSessao } from './hooks/useSessao'

export default function App() {
  const { estado, ocupado, erro, entrar, trocarBeneficiario, sair, tentarNovamente } = useSessao()

  if (estado.modo === 'demo' || estado.modo === 'autenticado') {
    const { modo, sessao } = estado

    return (
      <Painel
        key={sessao.beneficiarioId}
        sessao={sessao}
        sair={modo === 'autenticado' ? sair : undefined}
        trocarBeneficiario={modo === 'demo' ? trocarBeneficiario : undefined}
        trocando={ocupado}
        erroAcesso={erro}
      />
    )
  }

  return (
    <Acesso
      modo={estado.modo}
      ocupado={ocupado}
      erro={erro}
      entrar={entrar}
      tentarNovamente={tentarNovamente}
    />
  )
}
