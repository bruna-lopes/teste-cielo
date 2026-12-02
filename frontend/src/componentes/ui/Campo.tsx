import { useId } from 'react'
import type { ComponentProps, ReactNode } from 'react'
import estilos from './Campo.module.css'

function Rotulo({ id, rotulo, children }: { id: string; rotulo: string; children: ReactNode }) {
  return (
    <label className={estilos.campo} htmlFor={id}>
      {rotulo}
      {children}
    </label>
  )
}

type TextoProps = Omit<ComponentProps<'input'>, 'className'> & { rotulo: string }

export function CampoTexto({ rotulo, id, ...props }: TextoProps) {
  const idGerado = useId()
  const idCampo = id ?? idGerado
  return (
    <Rotulo id={idCampo} rotulo={rotulo}>
      <input {...props} id={idCampo} className={estilos.controle} />
    </Rotulo>
  )
}

type SelecaoProps = Omit<ComponentProps<'select'>, 'className'> & { rotulo: string; compacto?: boolean }

export function CampoSelecao({ rotulo, id, compacto, ...props }: SelecaoProps) {
  const idGerado = useId()
  const idCampo = id ?? idGerado
  return (
    <Rotulo id={idCampo} rotulo={rotulo}>
      <select {...props} id={idCampo} className={compacto ? `${estilos.controle} ${estilos.compacto}` : estilos.controle} />
    </Rotulo>
  )
}
