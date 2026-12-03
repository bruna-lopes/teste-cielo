export class ErroApi extends Error {
  constructor(readonly status: number) {
    super(`A API respondeu com HTTP ${status}.`)
    this.name = 'ErroApi'
  }
}

export async function requisitar<T>(caminho: string, opcoes?: RequestInit, token?: string): Promise<T> {
  const headers = new Headers(opcoes?.headers)
  if (token) headers.set('Authorization', `Bearer ${token}`)

  const resposta = await fetch(caminho, {
    ...opcoes,
    headers,
    credentials: 'omit',
    cache: 'no-store',
  })

  if (!resposta.ok) throw new ErroApi(resposta.status)
  return resposta.json() as Promise<T>
}

export function enviarJson(corpo: unknown, headers?: HeadersInit): RequestInit {
  const cabecalhos = new Headers(headers)
  cabecalhos.set('Content-Type', 'application/json')
  return { method: 'POST', headers: cabecalhos, body: JSON.stringify(corpo) }
}

const mensagens: Partial<Record<number, string>> = {
  400: 'Confira os dados do formulário.',
  401: 'A sessão de demonstração expirou. Atualize a página.',
  403: 'Registre a autorização deste beneficiário para o convênio selecionado.',
  404: 'Beneficiário ou convênio não encontrado. Para testar o Convênio A, use BEN-001 ou BEN-002.',
  409: 'A solicitação conflita com outra operação. Confira as parcelas e o histórico.',
  422: 'Uma ou mais parcelas não estão elegíveis. Atualize a agenda.',
  502: 'A Central enviou uma resposta inesperada. Confira o histórico antes de tentar novamente.',
  503: 'A Central está indisponível. Consulte o histórico para verificar se o envio foi registrado para recuperação automática.',
  504: 'A Central demorou para responder. Consulte o histórico para acompanhar a recuperação automática do envio.',
}

export function mensagemDaFalha(falha: unknown, mensagemDeRede: string) {
  if (!(falha instanceof ErroApi)) return mensagemDeRede
  return mensagens[falha.status] ?? 'Não foi possível acessar a Central. Tente novamente.'
}
