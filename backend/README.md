# Backend de portabilidade

## Executar no IntelliJ

Abra a pasta `backend` como projeto Maven no IntelliJ, selecione o JDK 25 e
execute **Central simulada** e **API - Demo** nas configurações de execução.
Elas ativam os perfis `central` e `demo`, respectivamente. Inicie o frontend
conforme o [README principal](../README.md#executar-a-partir-de-um-clone).

## Executar o backend com SQLite

Use um JDK 25, conforme a versão definida no `pom.xml`. No PowerShell, aponte
`JAVA_HOME` para a pasta do JDK.
Se você usa o JDK que acompanha o IntelliJ IDEA 2026.3 no Windows, por exemplo:

```powershell
$env:JAVA_HOME = 'C:\Program Files\JetBrains\IntelliJ IDEA 2026.3\jbr'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
& "$env:JAVA_HOME\bin\javac.exe" -version
```

Na mesma sessão, execute os comandos abaixo a partir da raiz do projeto.

```powershell
cd backend
.\mvnw.cmd '-Dspring-boot.run.profiles=demo' spring-boot:run
```

Se o Maven Wrapper falhar ao iniciar e você estiver usando o IntelliJ IDEA
2026.3, pode usar o Maven incluído na IDE. Na pasta `backend` e com
`JAVA_HOME` configurado, execute:

```powershell
$maven = 'C:\Program Files\JetBrains\IntelliJ IDEA 2026.3\plugins\maven-plugin\lib\maven3\bin\mvn.cmd'
& $maven '-Dspring-boot.run.profiles=demo' spring-boot:run
```

Em outro terminal, na pasta `backend`, inicie a Central com o perfil `central`:

```powershell
.\mvnw.cmd '-Dspring-boot.run.profiles=central' spring-boot:run
```

O backend de demonstração usa a porta `8080` e cria `portabilidade-demo.db`. A Central usa a porta
`8081` e cria `central.db`. O Flyway aplica as migrações de
`portabilidades`, `autorizacoes`, `solicitacoes_portabilidade`,
`parcelas_portabilidade` e `eventos_portabilidade`.
Para gravar em outro caminho, configure `SPRING_DATASOURCE_URL`
com uma URL `jdbc:sqlite:` apontando para um diretório existente.

No perfil `demo`, a interface abre diretamente com `BEN-001` e permite
selecionar `BEN-002`. O perfil é destinado aos dados fictícios e usa um arquivo
SQLite separado. O Compose ativa esse perfil na API e publica as portas
somente no endereço local.

Fora do perfil `demo`, a API autentica as rotas `/api/**` com `Authorization: Bearer <token>`. A
variável `PORTABILIDADE_ACESSO_TOKENS` recebe pares `beneficiario:token`
separados por vírgula. Cada token deve ser diferente e ter de 32 a 128
caracteres entre letras, números, `_` e `-`. Sem essa configuração, as rotas
da API recusam o acesso. O token limita agenda, opt-in, portabilidades e
histórico ao beneficiário correspondente. O painel web usa o perfil `demo` e
obtém a credencial de demonstração automaticamente.

Os UUIDs são armazenados como texto e as datas como inteiros em milissegundos
desde a época Unix. Os arquivos SQLite são ignorados pelo Git. A troca do
driver não importa registros já gravados no PostgreSQL.

Use `.\mvnw.cmd test` para executar os testes com um arquivo SQLite temporário.
No Linux e no macOS, use `sh ./mvnw` no lugar de `.\mvnw.cmd`.

## Testar a Central simulada

Para testar o opt-in pela API do backend, rode com os dois processos ativos:

```powershell
$api = 'http://localhost:8080/api'
$agenda = "$api/beneficiarios/BEN-001/agenda?convenioId=CONV-A"
$sessao = Invoke-RestMethod -Uri "$api/demo/sessao/BEN-001"
$auth = @{ Authorization = "Bearer $($sessao.token)" }
$body = @{ beneficiarioId = 'BEN-001'; convenioId = 'CONV-A' } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri "$api/autorizacoes" -Headers $auth -ContentType 'application/json' -Body $body
Invoke-RestMethod -Uri $agenda -Headers $auth
```

Antes do opt-in para o par beneficiário e convênio, o GET retorna `403`.
Repetir o POST devolve o ID previamente registrado. O backend chama a Central
em `http://127.0.0.1:8081` por padrão. Para mudar o endereço, defina
`CENTRAL_BASE_URL`.

Para testar a rota de diagnóstico do protocolo diretamente na Central:

```powershell
$url = 'http://localhost:8081/mock/central-convenios/portabilidades'
$operacao = Invoke-RestMethod -Method Post -Uri $url
Invoke-RestMethod -Uri "$url/$($operacao.protocolo)"
```

O POST retorna HTTP 202 com o protocolo, `PENDENTE` e o cabeçalho `Location`.
Repita o GET após 5 segundos para ver `CONFIRMADA`. A consulta calcula o
status a partir do horário previsto e do resultado final persistidos. O
protocolo continua consultável após reiniciar a Central.

| Parâmetro no POST | Resultado |
| --- | --- |
| Omitido ou `?falha=NENHUMA` | Confirma a operação após o atraso. |
| `?falha=REJEICAO` | Retorna 202 e a consulta passa a retornar `REJEITADA` após o atraso. |
| `?falha=TIMEOUT` | Aguarda 10 segundos e retorna HTTP 504 se o cliente ainda estiver aguardando. Nenhum protocolo é gravado. |

Os tempos podem ser configurados com `central.mock.atraso-confirmacao-ms` e
`central.mock.timeout-ms`. A API usa `/mock/central-convenios/operacoes-portabilidade`
para as operações da interface.

## Registrar uma portabilidade pela API

Após autorizar `BEN-001` no `CONV-A`, execute no PowerShell:

```powershell
$chave = [guid]::NewGuid().ToString()
$cabecalhos = $auth + @{ 'Idempotency-Key' = $chave }
$pedido = @{
    beneficiarioId = 'BEN-001'
    convenioId = 'CONV-A'
    parcelas = @('P-101', 'P-102')
    credorCessionario = 'CREDOR-DEMO'
    contaRecebimento = @{ banco = '001'; agencia = '1234'; conta = '56789-0' }
} | ConvertTo-Json -Depth 4
Invoke-RestMethod -Method Post -Uri 'http://localhost:8080/api/portabilidades' `
    -Headers $cabecalhos -ContentType 'application/json' -Body $pedido
```

O registro retorna `202` com `protocolo` e `status: PENDENTE`. Repita só o
`Invoke-RestMethod` para manter a chave. Enquanto o envio estiver em
recuperação, a repetição pode retornar `503`. Depois que o protocolo for
gravado, a mesma chave retorna o recibo original. A mesma chave com outro
conteúdo válido retorna `409`. Uma parcela portada ou ausente da agenda
retorna `422`.

Para simular a perda da primeira resposta, inicie a Central com o argumento
`--central.mock.perder-primeira-resposta=true` ou defina
`CENTRAL_MOCK_PERDER_PRIMEIRA_RESPOSTA=true` antes de subir o Compose. Use uma
chave nova na primeira tentativa. A Central grava uma vez e a API retorna
`504`. Acompanhe no histórico. O backend repete o envio com o corpo e a chave
originais para recuperar o protocolo automaticamente.

Para provocar um timeout do cliente HTTP, inicie a Central com
`--central.mock.atraso-primeiro-recibo-ms=6000` ou defina
`CENTRAL_MOCK_ATRASO_PRIMEIRO_RECIBO_MS=6000` no Compose. Use uma parcela disponível
e mantenha `CENTRAL_MOCK_PERDER_PRIMEIRA_RESPOSTA=false` para usar o atraso.
A Central grava a solicitação antes de atrasar o recibo. A API atinge o timeout
de três segundos, registra a falha e recupera o protocolo em segundo plano.

O opt-in e a agenda usam `X-Central-Request-Id` para vincular cada resposta à
sua requisição. O HMAC-SHA256 cobre o contexto da operação e o corpo do opt-in.
Na consulta da agenda, cobre o JSON com beneficiário e convênio obtidos da URL.
As respostas dessas rotas incluem o status HTTP e o corpo no cálculo da assinatura.
No fluxo de portabilidade, o envio, o recibo e os erros do envio usam a chave de
idempotência. Para os erros, o contexto da assinatura é `<status HTTP> POST
/mock/central-convenios/operacoes-portabilidade` e a assinatura inclui o corpo
da resposta. Se a API não validar a assinatura, o envio continua em recuperação.
A consulta de status usa o protocolo. `X-Central-Signature` carrega a assinatura.
Para substituir o segredo local de demonstração, configure o mesmo
`CENTRAL_HMAC_SECRET` nos dois serviços.

## Consultar o acompanhamento e a trilha

```powershell
$api = 'http://localhost:8080/api'
Invoke-RestMethod -Uri "$api/portabilidades?limite=10&convenioId=CONV-A" -Headers $auth
Invoke-RestMethod -Uri "$api/portabilidades/$chave" -Headers $auth
```

A listagem devolve até `limite` operações, da mais recente à mais antiga.
O limite padrão é 10 e o máximo é 50. Para obter a próxima página, envie
`proximoCursor` como `cursor` na consulta seguinte. `emAndamento` considera
todas as operações do beneficiário. `versaoAgenda` acompanha mudanças no
convênio informado em `convenioId`.

O detalhe usa o ID local, que é a chave de idempotência do POST, e mostra o
protocolo da Central, o status, a conta atualizada com o número mascarado e os
eventos em ordem. Operações sem recibo aparecem como `ENVIANDO` enquanto o
backend tenta recuperar o protocolo. O agendamento de envio fica no SQLite e
é retomado após reiniciar o backend. Se o protocolo não chegar em 15 minutos
após o registro, a operação passa para **Em reconciliação**. O backend repete o
envio a cada 15 minutos com a mesma chave de idempotência e mantém as parcelas
reservadas. Ao recuperar o protocolo, a operação volta para **Pendente** e
inicia um novo prazo de acompanhamento. Rejeições definitivas do envio são
registradas no histórico e liberam as parcelas.

Para operações que já têm protocolo, o backend agenda a próxima consulta no
SQLite. O intervalo cresce de 2 até 60 segundos. Em respostas pendentes,
`Retry-After` pode adiar a próxima tentativa. Se a Central estiver offline, o
job mantém a operação pendente e registra a falha. Após 15 minutos do recebimento
do protocolo sem conclusão, a operação passa para **Em reconciliação**. Nessa
etapa, o backend consulta a Central a cada 15 minutos, ou mais tarde se indicado
pelo `Retry-After`, e mantém as parcelas reservadas até receber o resultado.
Nos dois fluxos, os tempos são configuráveis por `portabilidade.poll.prazo-reconciliacao-ms` e
`portabilidade.poll.intervalo-reconciliacao-ms`. Reiniciar o backend preserva
o agendamento.

Para configurar a Central para rejeitar novas operações, use
`--central.mock.resultado-portabilidade=REJEITADA` na execução direta ou
`CENTRAL_MOCK_RESULTADO_PORTABILIDADE=REJEITADA` com Compose. Operações anteriores
mantêm o resultado originalmente gravado pela Central. Após uma rejeição,
uma nova solicitação para a mesma parcela deve usar uma chave nova.
