import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { createHmac, randomUUID } from 'node:crypto'
import { once } from 'node:events'
import { access, mkdtemp, realpath, rm } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { basename, dirname, join } from 'node:path'
import { DatabaseSync } from 'node:sqlite'
import { test } from 'node:test'
import { setTimeout as aguardar } from 'node:timers/promises'
import { fileURLToPath } from 'node:url'

const jar = fileURLToPath(new URL('../backend/target/backend-0.0.1-SNAPSHOT.jar', import.meta.url))
const segredoCentral = 'segredo-so-do-teste'
const java = process.env.JAVA_HOME
  ? join(process.env.JAVA_HOME, 'bin', process.platform === 'win32' ? 'java.exe' : 'java')
  : 'java'

async function ate(condicao, descricao, limiteMs = 35_000) {
  const fim = Date.now() + limiteMs
  while (Date.now() < fim) {
    const valor = await condicao()
    if (valor) return valor
    await aguardar(200)
  }
  throw new Error(descricao)
}

async function iniciar(ambiente, nome, ...configuracao) {
  const processo = spawn(java, [
    '-jar', jar, '--server.port=0', '--server.address=127.0.0.1',
    '--spring.main.banner-mode=off', `--central.hmac-secret=${segredoCentral}`,
    `--spring.datasource.url=jdbc:sqlite:${join(ambiente.pasta, `${nome}.db`)}`,
    ...configuracao,
  ], { cwd: ambiente.pasta, stdio: ['ignore', 'pipe', 'pipe'], windowsHide: true })
  ambiente.processos.add(processo)
  let saida = ''
  let porta
  let falha
  processo.on('error', (erro) => { falha = erro })
  for (const fluxo of [processo.stdout, processo.stderr]) {
    fluxo.setEncoding('utf8')
    fluxo.on('data', (trecho) => {
      saida = (saida + trecho).slice(-16_000)
      porta ??= /Tomcat started on port (\d+)/.exec(saida)?.[1]
    })
  }
  try {
    return await ate(async () => {
      if (falha) throw falha
      if (processo.exitCode !== null) throw new Error(`Processo terminou com código ${processo.exitCode}.`)
      if (!porta) return null
      const url = `http://127.0.0.1:${porta}`
      const health = await fetch(`${url}/actuator/health`, { signal: AbortSignal.timeout(2000) }).catch(() => null)
      return health?.ok ? { url, processo } : null
    }, 'Health check expirou.')
  } catch (erro) {
    throw new Error(`Falha ao iniciar ${nome}.\n${saida}`, { cause: erro })
  }
}

async function parar(processo) {
  if (!processo.pid || processo.exitCode !== null || processo.signalCode !== null) return
  const encerrado = once(processo, 'exit')
  processo.kill()
  await encerrado
}

async function requisitar(url, { status, corpo, chave, assinatura, token, requisicaoId }) {
  const resposta = await fetch(url, {
    method: corpo === undefined ? 'GET' : 'POST',
    headers: {
      ...(corpo !== undefined && { 'Content-Type': 'application/json' }),
      ...(chave && { 'Idempotency-Key': chave }),
      ...(assinatura && { 'X-Central-Signature': assinatura }),
      ...(requisicaoId && { 'X-Central-Request-Id': requisicaoId }),
      ...(token && { Authorization: `Bearer ${token}` }),
    },
    body: corpo === undefined ? undefined : JSON.stringify(corpo),
    signal: AbortSignal.timeout(8000),
  })
  const texto = await resposta.text()
  assert.equal(resposta.status, status, `${url} retornou ${resposta.status}: ${texto}`)
  return texto ? JSON.parse(texto) : null
}

const pedido = (convenioId, ...parcelas) => ({
  beneficiarioId: 'BEN-001',
  convenioId,
  parcelas,
  credorCessionario: 'CREDOR-DEMO',
  contaRecebimento: { banco: '001', agencia: '1234', conta: '56789-0' },
})

const agenda = (convenioId) => `/beneficiarios/BEN-001/agenda?convenioId=${convenioId}`
const optIn = (convenioId) => ({ beneficiarioId: 'BEN-001', convenioId })

function assinarCentral(operacao, id, corpo) {
  return createHmac('sha256', segredoCentral).update(`${operacao}\n${id}\n`).update(corpo).digest('hex')
}

function consultarBanco(ambiente, nome, sql) {
  const db = new DatabaseSync(join(ambiente.pasta, `${nome}.db`), { readOnly: true })
  try {
    return db.prepare(sql).all().map((linha) => ({ ...linha }))
  } finally {
    db.close()
  }
}

test('fluxo de portabilidade com Central e SQLite reais', { timeout: 180_000 }, async (t) => {
  await access(jar).catch(() => {
    assert.fail('Gere o JAR com o Maven Wrapper (package) antes de rodar este teste.')
  })
  const temporarios = await realpath(tmpdir())
  const ambiente = { pasta: await mkdtemp(join(temporarios, 'cielo-integracao-')), processos: new Set() }
  t.after(async () => {
    await Promise.all([...ambiente.processos].map(parar))
    const pasta = await realpath(ambiente.pasta)
    assert.equal(dirname(pasta), temporarios)
    assert.ok(basename(pasta).startsWith('cielo-integracao-'))
    await rm(pasta, { recursive: true, force: true, maxRetries: 3 })
  })

  const primeiraCentral = await iniciar(ambiente, 'central', '--spring.profiles.active=central',
    '--central.mock.atraso-confirmacao-ms=24000', '--central.mock.atraso-primeiro-recibo-ms=6000')
  const tokenA = randomUUID()
  const tokenB = randomUUID()
  const iniciarBackend = (urlCentral, ...configuracao) => iniciar(ambiente, 'backend',
    '--central.mock.enabled=false', `--central.base-url=${urlCentral}`, '--portabilidade.poll.tick-ms=200',
    `--portabilidade.acesso.tokens=BEN-001:${tokenA},BEN-002:${tokenB}`, ...configuracao)
  let backend = await iniciarBackend(primeiraCentral.url, '--portabilidade.envio.tick-ms=60000')
  const api = (rota, opcoes) => requisitar(`${backend.url}/api${rota}`, { token: tokenA, ...opcoes })
  const detalhe = (chave) => api(`/portabilidades/${chave}`, { status: 200 })
  const chave = randomUUID()
  const solicitacao = pedido('CONV-A', 'P-102', 'P-101')

  await t.test('exige um token válido e valida o beneficiário em consultas e escritas', async () => {
    await api('/demo/sessao/BEN-001', { status: 401, token: null })
    await api('/demo/sessao/BEN-001', { status: 404 })
    await api('/portabilidades', { status: 401, token: null })
    await api('/portabilidades', { status: 401, token: randomUUID(), corpo: solicitacao, chave })
    assert.deepEqual(await api('/sessao', { status: 200, token: tokenB }), { beneficiarioId: 'BEN-002' })
    await api(agenda('CONV-A'), { status: 403, token: tokenB })
    await api('/autorizacoes', { status: 403, token: tokenB, corpo: optIn('CONV-A') })
    await api('/portabilidades', { status: 403, token: tokenB, corpo: solicitacao, chave })
  })

  await t.test('abre sessões para os dois beneficiários somente no perfil de demonstração', async (t) => {
    const demo = await iniciar(ambiente, 'demo', '--spring.profiles.active=demo')
    const apiDemo = (rota, opcoes) => requisitar(`${demo.url}/api${rota}`, opcoes)
    try {
      for (const beneficiarioId of ['BEN-001', 'BEN-002']) {
        const sessao = await apiDemo(`/demo/sessao/${beneficiarioId}`, { status: 200 })
        assert.equal(sessao.beneficiarioId, beneficiarioId)
        assert.deepEqual(await apiDemo('/sessao', { status: 200, token: sessao.token }), { beneficiarioId })
      }
      await apiDemo('/demo/sessao/BEN-003', { status: 404 })
      await apiDemo('/portabilidades', { status: 401 })

      await t.test('publica o Swagger da API com autenticação Bearer', async () => {
        const pagina = await fetch(`${demo.url}/swagger-ui.html`, { signal: AbortSignal.timeout(8000) })
        assert.equal(pagina.status, 200)
        assert.match(await pagina.text(), /Swagger UI/)
        const configuracao = await requisitar(`${demo.url}/v3/api-docs/swagger-config`, { status: 200 })
        assert.equal(configuracao.url, '/v3/api-docs')
        const especificacao = await requisitar(`${demo.url}/v3/api-docs`, { status: 200 })
        assert.equal(especificacao.components.securitySchemes.bearerAuth.scheme, 'bearer')
        assert.deepEqual(especificacao.security, [{ bearerAuth: [] }])
        assert.deepEqual(especificacao.paths['/api/demo/sessao/{beneficiario}'].get.security, [])
        assert.ok(especificacao.paths['/api/portabilidades'].post)
        assert.ok(Object.keys(especificacao.paths).every((rota) => rota.startsWith('/api/')))
        await requisitar(`${primeiraCentral.url}/v3/api-docs`, { status: 403 })
      })
    } finally {
      await parar(demo.processo)
    }
  })

  await t.test('exige opt-in, parcela elegível e assinatura válida', async () => {
    await api(agenda('CONV-A'), { status: 403 })
    await api('/portabilidades', { status: 403, corpo: solicitacao, chave })
    const criada = await api('/autorizacoes', { status: 201, corpo: optIn('CONV-A') })
    const repetida = await api('/autorizacoes', { status: 200, corpo: optIn('CONV-A') })
    assert.equal(repetida.id, criada.id)
    await api(agenda('CONV-B'), { status: 403 })
    await api('/portabilidades', { status: 422, corpo: pedido('CONV-A', 'P-104'), chave })
    const centralUrl = `${primeiraCentral.url}/mock/central-convenios`
    const requisicaoId = randomUUID()
    const assinar = (operacao, corpo) => assinarCentral(operacao, requisicaoId, JSON.stringify(corpo))
    await requisitar(`${centralUrl}/autorizacoes`, {
      status: 401, corpo: optIn('CONV-B'), requisicaoId,
      assinatura: assinar('POST /mock/central-convenios/autorizacoes', optIn('CONV-A')),
    })
    await requisitar(`${centralUrl}${agenda('CONV-A')}`, {
      status: 401, requisicaoId,
      assinatura: assinar('GET /mock/central-convenios/beneficiarios/{beneficiarioId}/agenda', optIn('CONV-B')),
    })
    await requisitar(`${primeiraCentral.url}/mock/central-convenios/operacoes-portabilidade`, {
      status: 401, corpo: solicitacao, chave, assinatura: '0'.repeat(64),
    })
  })

  await t.test('recupera o protocolo após timeout real e reinício sem reenvio do cliente', async () => {
    const inicio = performance.now()
    await api('/portabilidades', { status: 504, corpo: solicitacao, chave })
    assert.ok(performance.now() - inicio >= 2500, 'O cliente deve aguardar o próprio timeout.')
    const aguardando = await detalhe(chave)
    assert.equal(aguardando.status, 'ENVIANDO')
    assert.equal(aguardando.protocolo, null)
    assert.ok(aguardando.eventos.some((evento) => evento.tipo === 'FALHA_NO_ENVIO' && evento.detalhe.includes('HTTP 504')))
    const [central] = consultarBanco(ambiente, 'central', 'SELECT protocolo FROM portabilidades')
    await api('/portabilidades', { status: 503, corpo: solicitacao, chave })
    await parar(backend.processo)
    backend = await iniciarBackend(primeiraCentral.url, '--portabilidade.envio.tick-ms=200')
    await ate(async () => (await detalhe(chave)).protocolo === central.protocolo,
      'O backend não recuperou o protocolo automaticamente.')
    const reenvios = [
      solicitacao, pedido('CONV-A', 'P-101', 'P-102'), solicitacao, solicitacao,
    ]
    const recibos = await Promise.all(reenvios.map((corpo) => api('/portabilidades', { status: 202, corpo, chave })))
    for (const recibo of recibos) assert.equal(recibo.protocolo, central.protocolo)
    assert.equal(consultarBanco(ambiente, 'central', 'SELECT protocolo FROM portabilidades').length, 1)
    assert.equal(consultarBanco(ambiente, 'backend', 'SELECT protocolo FROM solicitacoes_portabilidade').length, 1)
    await api('/portabilidades', { status: 409, corpo: pedido('CONV-A', 'P-101'), chave })
    await api('/portabilidades', { status: 409, corpo: solicitacao, chave: randomUUID() })
    assert.deepEqual(await api('/portabilidades?convenioId=CONV-A', { status: 200, token: tokenB }), {
      operacoes: [], proximoCursor: null, emAndamento: false, versaoAgenda: 0,
    })
    await api(`/portabilidades/${chave}`, { status: 404, token: tokenB })
    await api('/portabilidades', {
      status: 404, token: tokenB, corpo: { ...pedido('CONV-A', 'P-201'), beneficiarioId: 'BEN-002' }, chave,
    })
    const parcelas = await api(agenda('CONV-A'), { status: 200 })
    assert.equal(parcelas.find((parcela) => parcela.parcelaId === 'P-101').status, 'EM_PORTABILIDADE')
  })

  await t.test('retoma após falha e reinício e confirma a atualização de conta', async () => {
    await parar(primeiraCentral.processo)
    await ate(async () => (await detalhe(chave)).eventos.some((evento) => evento.tipo === 'FALHA_NA_CONSULTA'),
      'A indisponibilidade da Central não foi registrada.')
    assert.equal((await detalhe(chave)).contaAtualizada, null)
    await parar(backend.processo)

    const central = await iniciar(ambiente, 'central', '--spring.profiles.active=central',
      '--central.mock.atraso-confirmacao-ms=1500', '--central.mock.resultado-portabilidade=REJEITADA')
    backend = await iniciarBackend(central.url)
    const confirmada = await ate(async () => {
      const operacao = await detalhe(chave)
      return operacao.status === 'CONFIRMADA' && operacao
    }, 'A operação não foi confirmada após o reinício.')
    assert.equal(confirmada.contaAtualizada, '001 / 1234 / final 89-0')
    assert.deepEqual(
      confirmada.eventos.filter(({ tipo }) => tipo !== 'FALHA_NA_CONSULTA').map(({ tipo }) => tipo),
      ['SOLICITADA', 'FALHA_NO_ENVIO', 'PROTOCOLO_RECEBIDO', 'CONFIRMADA', 'CONTA_ATUALIZADA'],
    )
    const parcelas = await api(agenda('CONV-A'), { status: 200 })
    assert.equal(parcelas.find((parcela) => parcela.parcelaId === 'P-101').status, 'PORTADA')
  })

  await t.test('registra rejeição sem atualizar conta e libera parcela', async () => {
    const idRejeitada = randomUUID()
    await api('/autorizacoes', { status: 201, corpo: optIn('CONV-B') })
    await api('/portabilidades', { status: 202, corpo: pedido('CONV-B', 'P-103'), chave: idRejeitada })
    const rejeitada = await ate(async () => {
      const operacao = await detalhe(idRejeitada)
      return operacao.status === 'REJEITADA' && operacao
    }, 'A alteração para REJEITADA não apareceu no histórico.')
    assert.ok(rejeitada.motivoRejeicao)
    assert.equal(rejeitada.contaAtualizada, null)
    assert.deepEqual(rejeitada.eventos.map(({ tipo }) => tipo), ['SOLICITADA', 'PROTOCOLO_RECEBIDO', 'REJEITADA'])
    assert.equal((await api(agenda('CONV-B'), { status: 200 }))[0].status, 'ABERTA')
    assert.deepEqual(consultarBanco(ambiente, 'backend', `
      SELECT parcela_id, banco, conta FROM parcelas_portabilidade WHERE conta IS NOT NULL ORDER BY parcela_id
    `), [{ parcela_id: 'P-101', banco: '001', conta: '56789-0' }, { parcela_id: 'P-102', banco: '001', conta: '56789-0' }])
    const historico = await api('/portabilidades?convenioId=CONV-B', { status: 200 })
    assert.deepEqual(historico.operacoes.map(({ id }) => id), [idRejeitada, chave])
    assert.equal(historico.proximoCursor, null)
    assert.equal(historico.emAndamento, false)
    assert.ok(Number.isSafeInteger(historico.versaoAgenda) && historico.versaoAgenda > 0)

    const rotaPaginada = '/portabilidades?limite=1&convenioId=CONV-B'
    const primeira = await api(rotaPaginada, { status: 200 })
    assert.deepEqual(primeira.operacoes, [historico.operacoes[0]])
    assert.equal(typeof primeira.proximoCursor, 'string')
    assert.ok(primeira.proximoCursor.length > 0)

    const segunda = await api(`${rotaPaginada}&cursor=${encodeURIComponent(primeira.proximoCursor)}`, { status: 200 })
    assert.deepEqual(segunda.operacoes, [historico.operacoes[1]])
    assert.equal(segunda.proximoCursor, null)
  })
})
