import type { FormEvent } from 'react'
import { Botao } from '../ui/Botao'
import { CampoTexto } from '../ui/Campo'
import { Cartao } from '../ui/Cartao'
import { Mensagem } from '../ui/Mensagem'
import estilos from './Acesso.module.css'

type Props = {
  modo: 'carregando' | 'indisponivel' | 'protegido'
  ocupado: boolean
  erro: string
  entrar: (token: string) => Promise<void>
  tentarNovamente: () => void
}

export function Acesso({ modo, ocupado, erro, entrar, tentarNovamente }: Props) {
  function enviar(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const dados = new FormData(event.currentTarget)
    const token = String(dados.get('token') ?? '').trim()
    void entrar(token)
  }

  return (
    <main className={estilos.acesso}>
      {modo === 'carregando' && <p role="status">Carregando portabilidade…</p>}
      {modo === 'indisponivel' && (
        <>
          <p role="alert">Não foi possível acessar o backend.</p>
          <Botao larguraTotal onClick={tentarNovamente}>Tentar novamente</Botao>
        </>
      )}
      {modo === 'protegido' && (
        <Cartao titulo="Acessar portabilidade" nivel="h1">
          <form className={estilos.formulario} onSubmit={enviar}>
            <CampoTexto rotulo="Token de acesso" name="token" type="password" autoComplete="off" required />
            <Botao type="submit" larguraTotal disabled={ocupado}>{ocupado ? 'Entrando…' : 'Entrar'}</Botao>
          </form>
          {erro && <Mensagem variante="erro" role="alert">{erro}</Mensagem>}
        </Cartao>
      )}
    </main>
  )
}
