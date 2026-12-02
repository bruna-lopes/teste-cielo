# Backend de portabilidade

## Subir o PostgreSQL e o backend

Você precisa do Docker Desktop em execução e de um JDK 25, conforme a versão
definida no `pom.xml`. No PowerShell, aponte `JAVA_HOME` para a pasta do JDK.
Se você usa o JDK que acompanha o IntelliJ IDEA 2026.3 no Windows, por exemplo:

```powershell
$env:JAVA_HOME = 'C:\Program Files\JetBrains\IntelliJ IDEA 2026.3\jbr'
& "$env:JAVA_HOME\bin\javac.exe" -version
```

Na mesma sessão, execute os comandos abaixo a partir da raiz do projeto.

```powershell
cd backend
docker compose up -d --wait
.\mvnw.cmd spring-boot:run
```

Se o Maven Wrapper falhar ao iniciar e você estiver usando o IntelliJ IDEA
2026.3, pode usar o Maven incluído na IDE. Na pasta `backend` e com
`JAVA_HOME` configurado, execute:

```powershell
$maven = 'C:\Program Files\JetBrains\IntelliJ IDEA 2026.3\plugins\maven-plugin\lib\maven3\bin\mvn.cmd'
& $maven spring-boot:run
```

O PostgreSQL 17 fica disponível em `localhost:5432`, com banco `portabilidade`,
usuário `cielo` e senha local `cielo_local`. O volume do Docker mantém os dados
quando o contêiner é recriado. Em outro ambiente, configure
`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` e
`SPRING_DATASOURCE_PASSWORD`.

Na inicialização do backend, o Flyway executa as migrações em
`src/main/resources/db/migration`. A primeira cria a tabela `portabilidades`.
Para conferir a migração, execute em outro terminal, na pasta `backend`:

```powershell
docker compose exec postgres psql -U cielo -d portabilidade -c 'SELECT * FROM portabilidades;'
```

## Testar a Central simulada

```powershell
$url = 'http://localhost:8080/mock/central-convenios/portabilidades'
$operacao = Invoke-RestMethod -Method Post -Uri $url
Invoke-RestMethod -Uri "$url/$($operacao.protocolo)"
```

O POST retorna HTTP 202 com o protocolo, `PENDENTE` e o cabeçalho `Location`.
Repita o GET após 5 segundos para ver `CONFIRMADA`. A consulta calcula o
status a partir do horário previsto e do resultado final persistidos. O
protocolo continua consultável após reiniciar o backend.

| Parâmetro no POST | Resultado |
| --- | --- |
| Omitido ou `?falha=NENHUMA` | Confirma a operação após o atraso. |
| `?falha=REJEICAO` | Retorna 202 e a consulta passa a retornar `REJEITADA` após o atraso. |
| `?falha=TIMEOUT` | Aguarda 10 segundos e retorna HTTP 504 se o cliente ainda estiver aguardando. Nenhum protocolo é gravado. |

Os tempos podem ser configurados com `central.mock.atraso-confirmacao-ms` e
`central.mock.timeout-ms`. Para parar o banco preservando o volume, use
`docker compose stop`.
