import type { ComponentProps } from 'react'
import estilos from './Mensagem.module.css'

type Props = ComponentProps<'p'> & { variante?: 'nota' | 'erro' }

export function Mensagem({ variante = 'nota', className, ...props }: Props) {
  const classes = className ? `${estilos[variante]} ${className}` : estilos[variante]
  return <p {...props} className={classes} />
}
