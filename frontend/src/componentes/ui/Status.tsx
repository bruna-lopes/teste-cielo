import type { ComponentProps } from 'react'
import estilos from './Status.module.css'

export type VarianteStatus = 'positivo' | 'neutro' | 'pendente' | 'erro'

type Props = Omit<ComponentProps<'span'>, 'className'> & { variante: VarianteStatus }

export function Status({ variante, ...props }: Props) {
  return <span {...props} className={`${estilos.status} ${estilos[variante]}`} />
}
