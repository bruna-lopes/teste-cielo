import { useId } from 'react'
import type { ReactNode } from 'react'
import estilos from './Cartao.module.css'

type Props = {
  titulo: string
  tituloId?: string
  nivel?: 'h1' | 'h2'
  className?: string
  children: ReactNode
}

export function Cartao({ titulo, tituloId, nivel: Titulo = 'h2', className, children }: Props) {
  const idGerado = useId()
  const id = tituloId ?? idGerado
  const classes = className ? `${estilos.cartao} ${className}` : estilos.cartao

  return (
    <section className={classes} aria-labelledby={id}>
      <Titulo id={id} className={Titulo === 'h2' ? estilos.tituloSecao : undefined}>{titulo}</Titulo>
      {children}
    </section>
  )
}
