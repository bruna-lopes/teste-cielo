import { Botao } from '../ui/Botao'
import estilos from './InicioDemonstracao.module.css'

type Props = {
  modo: 'carregando' | 'indisponivel' | 'sem-demonstracao'
  tentarNovamente: () => void
}

export function InicioDemonstracao({ modo, tentarNovamente }: Props) {
  return (
    <main className={estilos.inicio}>
      {modo === 'carregando' ? <p role="status">Carregando portabilidade…</p> : (
        <>
          <p role="alert">
            {modo === 'sem-demonstracao'
              ? <>Inicie o backend com o perfil <code>demo</code> para abrir o painel.</>
              : 'Não foi possível acessar o backend.'}
          </p>
          <Botao larguraTotal onClick={tentarNovamente}>Tentar novamente</Botao>
        </>
      )}
    </main>
  )
}
