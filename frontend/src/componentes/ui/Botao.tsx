import type { ComponentProps } from 'react'
import estilos from './Botao.module.css'

type Props = ComponentProps<'button'> & {
  variante?: 'primario' | 'secundario'
  larguraTotal?: boolean
}

export function Botao({ variante = 'primario', larguraTotal, className, type = 'button', ...props }: Props) {
  const classes = [estilos[variante], larguraTotal && estilos.larguraTotal, className].filter(Boolean).join(' ')
  return <button {...props} type={type} className={classes} />
}
