import estilos from './Navegacao.module.css'

export type Aba = 'nova' | 'historico'

type Props = {
  aba: Aba
  selecionarAba: (aba: Aba) => void
}

export function Navegacao({ aba, selecionarAba }: Props) {
  return (
    <aside className={estilos.sidebar}>
      <div className={estilos.marca}>Portabilidade</div>
      <nav className={estilos.menu} aria-label="Navegação principal">
        <button type="button" aria-current={aba === 'nova' ? 'page' : undefined} onClick={() => selecionarAba('nova')}>
          <span aria-hidden="true">＋</span> Nova operação
        </button>
        <button type="button" aria-current={aba === 'historico' ? 'page' : undefined} onClick={() => selecionarAba('historico')}>
          <span aria-hidden="true">☷</span> Histórico
        </button>
      </nav>
    </aside>
  )
}
