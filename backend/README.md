# Backend de portabilidade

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
.\mvnw.cmd '-Dspring-boot.run.arguments=--central.mock.enabled=false' spring-boot:run
```

Se o Maven Wrapper falhar ao iniciar e você estiver usando o IntelliJ IDEA
2026.3, pode usar o Maven incluído na IDE. Na pasta `backend` e com
`JAVA_HOME` configurado, execute:

```powershell
$maven = 'C:\Program Files\JetBrains\IntelliJ IDEA 2026.3\plugins\maven-plugin\lib\maven3\bin\mvn.cmd'
& $maven '-Dspring-boot.run.arguments=--central.mock.enabled=false' spring-boot:run
```

Em outro terminal, na pasta `backend`, inicie a Central com o perfil `central`:

```powershell
.\mvnw.cmd '-Dspring-boot.run.profiles=central' spring-boot:run
```

O backend usa a porta `8080` e cria `portabilidade.db`. A Central usa a porta
`8081` e cria `central.db`. O Flyway aplica as migrações de
`portabilidades`, `autorizacoes`, `solicitacoes_portabilidade`,
`parcelas_portabilidade` e `eventos_portabilidade`.
Para gravar em outro caminho, configure `SPRING_DATASOURCE_URL`
com uma URL `jdbc:sqlite:` apontando para um diretório existente.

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
$body = @{ beneficiarioId = 'BEN-001'; convenioId = 'CONV-A' } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri "$api/autorizacoes" -ContentType 'application/json' -Body $body
Invoke-RestMethod -Uri $agenda
```

Antes do opt-in para o par beneficiário e convênio, o GET retorna `403`.
Repetir o POST devolve o ID previamente registrado. O backend chama a Central
em `http://127.0.0.1:8081` por padrão. Para mudar o endereço, defina
`CENTRAL_BASE_URL`.

Para testar o protocolo de portabilidade diretamente na Central:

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
`central.mock.timeout-ms`.

## Registrar uma portabilidade pela API

Após autorizar `BEN-001` no `CONV-A`, execute no PowerShell:

```powershell
$chave = [guid]::NewGuid().ToString()
$cabecalhos = @{ 'Idempotency-Key' = $chave }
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
`Invoke-RestMethod` para manter a chave. A mesma chave com outro conteúdo válido
retorna `409`. Uma parcela portada ou ausente da agenda retorna `422`.

Para simular a perda da primeira resposta, inicie a Central com o argumento
`--central.mock.perder-primeira-resposta=true` ou defina
`CENTRAL_MOCK_PERDER_PRIMEIRA_RESPOSTA=true` antes de subir o Compose. Use uma
chave nova na primeira tentativa. A Central grava uma vez, a API recebe `504`
e o reenvio com o mesmo corpo e chave recupera o protocolo. Na interface, mantenha
a página aberta e reenvie com os mesmos dados para reaproveitar a chave.

O backend e a Central usam HMAC-SHA256 no registro. A assinatura cobre o
contexto da mensagem, a chave de idempotência e os bytes do corpo HTTP. O backend
verifica o recibo assinado antes de gravar o protocolo. Para substituir o segredo
local de demonstração, configure o mesmo `CENTRAL_HMAC_SECRET` nos dois serviços.

## Consultar o acompanhamento e a trilha

```powershell
$api = 'http://localhost:8080/api'
Invoke-RestMethod -Uri "$api/portabilidades"
Invoke-RestMethod -Uri "$api/portabilidades/$chave"
```

O detalhe usa o ID local, que é a chave de idempotência do POST, e mostra o
protocolo da Central, o status, a conta atualizada com o número mascarado e os
eventos em ordem. Operações que perderam a resposta inicial aparecem como
`ENVIANDO` até um reenvio com a mesma chave recuperar o protocolo.

Para operações que já têm protocolo, o backend agenda a próxima consulta no
SQLite. O intervalo cresce de 2 até 60 segundos. Em respostas pendentes,
`Retry-After` pode adiar a próxima tentativa. Se a Central estiver offline, o
job mantém o estado pendente e registra a falha. Reiniciar o backend preserva
o agendamento.

Para configurar a Central para rejeitar novas operações, use
`--central.mock.resultado-portabilidade=REJEITADA` na execução direta ou
`CENTRAL_MOCK_RESULTADO_PORTABILIDADE=REJEITADA` com Compose. Operações anteriores
mantêm o resultado originalmente gravado pela Central. Após uma rejeição,
uma nova solicitação para a mesma parcela deve usar uma chave nova.
