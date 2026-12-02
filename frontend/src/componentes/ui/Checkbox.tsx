import type { ComponentProps } from 'react'
import estilos from './Checkbox.module.css'

type Props = Omit<ComponentProps<'input'>, 'type' | 'className' | 'ref'> & { indeterminado?: boolean }

export function Checkbox({ indeterminado = false, ...props }: Props) {
  return (
    <input
      {...props}
      type="checkbox"
      className={estilos.checkbox}
      ref={(input) => {
        if (input) input.indeterminate = indeterminado
      }}
    />
  )
}
