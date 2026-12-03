# Portabilidade de convênios

Projeto fullstack para simular a portabilidade de parcelas de desconto em folha.
Nesta etapa, a interface registra a autorização do beneficiário e consulta
a agenda da Central simulada por meio do backend. Também permite solicitar a
portabilidade, acompanha a confirmação e exibe a trilha de auditoria. Os dados
de demonstração são fictícios.

## Executar a partir de um clone

Instale Git, JDK 25 e Node.js 24 atualizado (24.15 ou posterior na linha 24).
O SQLite vem com o driver Java, e o Flyway cria as tabelas
automaticamente. Para configurar o Java no Windows, veja o
[README do backend](backend/README.md).

```bash
git clone https://github.com/bruna-lopes/teste-cielo.git
cd teste-cielo
```

### Backend no IntelliJ IDEA

1. No IntelliJ IDEA, vá em **File > Open**, selecione a pasta `backend` do clone
   e importe o projeto Maven pelo `pom.xml`.
2. Em **File > Project Structure > Project**, selecione o JDK 25 em **SDK**.
   Aguarde o IntelliJ importar as dependências do Maven.
3. No seletor de configurações de execução, escolha **Central simulada** e
   clique em **Run**. Ela usa o perfil `central` e a porta `8081`.
4. Com a Central em execução, selecione **API - Demo** e clique em **Run**.
   A API usa o perfil `demo` e a porta `8080`.
5. Com os dois serviços ativos, siga os passos em [Frontend](#frontend).

### Backend pelo terminal

Abra dois terminais na raiz do projeto. Compile o JAR uma vez no primeiro
terminal e aguarde o build antes de iniciar a Central.

**Terminal 1 — API**

```powershell
cd backend
.\mvnw.cmd package
java -jar target/backend-0.0.1-SNAPSHOT.jar --spring.profiles.active=demo
```

**Terminal 2 — Central simulada**

```powershell
cd backend
java -jar target/backend-0.0.1-SNAPSHOT.jar --spring.profiles.active=central
```

Em Linux ou macOS, use `sh ./mvnw` no lugar de `.\mvnw.cmd`.

### Frontend

Com a API e a Central em execução, abra um terminal na raiz do clone. Entre
em `frontend` e instale as dependências com `npm install` antes de iniciar o Vite.

```powershell
cd frontend
npm.cmd install
npm.cmd run dev
```

No Linux e no macOS, use `npm` no lugar de `npm.cmd`.

1. Abra **http://localhost:3000**. O painel abre com `BEN-001` e **Convênio A**.
   Em um banco novo, clique em **Consultar agenda** para ver o bloqueio. Marque
   o consentimento e clique em **Registrar autorização**. A tela exibe o ID
   recebido da Central e carrega a agenda. Selecione `P-101` e `P-102` para
   chegar a **R$ 360,00**. A parcela portada fica desabilitada.
   Troque para **Convênio B** e consulte para demonstrar que a autorização
   vale apenas para o convênio selecionado.
2. No **Convênio A**, selecione as parcelas e preencha a conta fictícia
   `001`, agência `1234`, conta `56789-0`. Clique em **Solicitar portabilidade**.
   A tela mostra o protocolo e o status. Aguarde alguns segundos para ver
   **Confirmada** e o evento **Conta de recebimento atualizada**.
3. Clique em **Consultar agenda** para conferir que as parcelas confirmadas
   aparecem como portadas. Em **Histórico**, selecione uma operação para ver
   seus eventos.
4. Para parar os serviços, use `Ctrl+C` nos terminais e **Stop** nas execuções
   do IntelliJ. Os arquivos locais
   `backend/portabilidade-demo.db` e `backend/central.db` preservam os dados.

Para repetir a demonstração, selecione `BEN-002` no campo **Beneficiário** e
use o **Convênio A**. As parcelas abertas `P-201` e `P-202` totalizam **R$ 275,50**.
A autorização desse beneficiário é independente da registrada para `BEN-001`.

### Opção com Docker

Com Docker e Compose instalados, execute na raiz:

```bash
docker compose up --build --wait
```

As portas são as mesmas da execução direta. Cada processo Java tem seu
próprio volume SQLite. Use `docker compose ps` para conferir os três serviços,
`docker compose logs --tail=100 backend central frontend` para diagnóstico
e `docker compose down` para parar, preservando os volumes.

## Documentação da API (Swagger)

Com o backend em execução, abra o [Swagger UI](http://localhost:8080/swagger-ui.html)
para consultar e testar as rotas. A [especificação OpenAPI](http://localhost:8080/v3/api-docs)
também está disponível em JSON.

No perfil `demo`, execute `GET /api/demo/sessao/{beneficiario}` no Swagger com
`BEN-001`. Copie o valor de `token` da resposta e cole em **Authorize**, sem
incluir o prefixo `Bearer`. Em seguida, teste `GET /api/sessao` para conferir
qual beneficiário está autenticado. Fora do perfil `demo`, use um dos tokens
configurados para a API.

## Verificar a API e a Central simulada

No PowerShell, use `curl.exe` nos exemplos abaixo se `curl` for um alias da máquina.

```bash
curl -i http://localhost:3000/api/health
curl -i -X POST http://localhost:8081/mock/central-convenios/portabilidades
```

O primeiro comando passa pelo proxy do Vite ou do Nginx e consulta o Actuator
no backend.
O segundo usa a rota de diagnóstico da Central. Ela retorna `202`, um protocolo e o cabeçalho `Location`.
Copie o caminho retornado e consulte:

```bash
curl -i http://localhost:8081/mock/central-convenios/portabilidades/SEU_PROTOCOLO
```

A resposta é `PENDENTE` durante o atraso padrão de cinco segundos e depois
`CONFIRMADA`. Acrescente `?falha=REJEICAO` ou `?falha=TIMEOUT` ao POST
para reproduzir os demais cenários. Veja o [README do backend](backend/README.md)
para propriedades e execução direta.

Para testar o fluxo da interface pela API, use `POST /api/autorizacoes` com
`{"beneficiarioId":"BEN-001","convenioId":"CONV-A"}` e consulte
`GET /api/beneficiarios/BEN-001/agenda?convenioId=CONV-A`.
Para chamadas diretas à API, obtenha a credencial do perfil `demo` conforme o
[README do backend](backend/README.md#testar-a-central-simulada).
O primeiro registro devolve `201`. Repetir a autorização para o mesmo par
devolve `200` com o mesmo ID. A consulta sem opt-in devolve `403`.

Para registrar uma portabilidade pela API após o opt-in, use `POST /api/portabilidades`
com um UUID no cabeçalho `Idempotency-Key`. O [README do backend](backend/README.md)
tem um exemplo executável. Para demonstrar um timeout no fluxo da interface,
inicie a Central com `--central.mock.atraso-primeiro-recibo-ms=6000` ou use
`CENTRAL_MOCK_ATRASO_PRIMEIRO_RECIBO_MS=6000` no Compose. A Central grava a
operação e atrasa o primeiro recibo. A API retorna `504` ao atingir seu limite
de três segundos e recupera o protocolo automaticamente. Acompanhe em **Histórico**.

Para demonstrar rejeição, reinicie apenas a Central com
`--central.mock.resultado-portabilidade=REJEITADA` e solicite uma nova operação
com uma parcela disponível. No Compose, defina
`CENTRAL_MOCK_RESULTADO_PORTABILIDADE=REJEITADA` e recrie o serviço `central`.
O histórico mostra o motivo da rejeição e a conta da parcela fica sem alteração.

## Testes e validação

Com JDK 25 e Node.js 24.15 ou posterior na linha 24, rode a partir da raiz no PowerShell:

```powershell
Push-Location backend
.\mvnw.cmd package
Pop-Location
Push-Location frontend
npm.cmd ci
npm.cmd run build
npm.cmd test
Pop-Location
node --test scripts/teste-integracao.mjs
```

No Linux ou macOS, troque `.\mvnw.cmd` por `sh ./mvnw` e `npm.cmd` por `npm`.
O Maven roda os testes JUnit e gera o JAR. O teste HTTP usa esse mesmo JAR,
inicia backend e Central em portas livres e trabalha com SQLite temporário.
Ele cobre autenticação, isolamento entre beneficiários, opt-in, parcelas
elegíveis, HMAC inválido, recuperação automática após timeout real e
reinício, reenvios concorrentes, falha durante a consulta, confirmação com
atualização da conta e rejeição sem alteração. Os bancos da demonstração
ficam fora desses testes.

O GitHub Actions está configurado para repetir o build e os testes em Linux e
Windows a cada push ou pull request.

## Arquitetura para a entrevista

No backend, os pacotes `controller` recebem requisições e montam respostas HTTP.
Os casos de uso ficam em `service`, as regras de portabilidade ficam em
`dominio` e os formatos de entrada e saída ficam em `contrato`. Os serviços
dependem das interfaces em `service.porta`. O pacote `infra` implementa as
integrações com HTTP, JSON e SQLite e aciona o acompanhamento agendado. O
pacote `config` conecta as implementações aos serviços com Spring.

1. **Docker Compose.** As ferramentas de compilação ficam nos contêineres.
   A imagem Java usa Maven e JDK 25 para rodar os testes e empacotar o JAR.
   A imagem web usa Node 24, `npm ci` e o lockfile para compilar o React.
2. **Frontend → proxy → backend.** O Vite faz o proxy de `/api/` no modo local.
   No Compose, o Nginx serve o build do React e faz o proxy. O navegador usa a
   mesma origem para a página e a API nos dois modos.
3. **Backend e Central.** Os dois processos partem do mesmo código Java nesta
   etapa. A variável `CENTRAL_MOCK_ENABLED` ativa as rotas do mock no serviço
   `central`. O backend usa `RestClient` e seu destino é configurável por
   `CENTRAL_BASE_URL`. A Central verifica o consentimento no SQLite antes de
   devolver parcelas. O HMAC-SHA256 protege o opt-in, a consulta da agenda e os
   pedidos, recibos e resultados do fluxo de portabilidade. Na agenda, a
   assinatura também cobre os identificadores do beneficiário e do convênio.
4. **Banco e inicialização.** O SQLite roda dentro de cada processo Java e
   persiste em arquivo. O Flyway prepara as tabelas na inicialização. Com Compose,
   o frontend aguarda os serviços Java ficarem saudáveis pelo Actuator.
5. **Idempotência e reserva de parcelas.** A restrição única por beneficiário e
   convênio evita opt-ins duplicados. A portabilidade também usa uma chave única
   nos dois bancos. Se a Central gravar a operação antes de perder a resposta, o
   backend repete o envio com a mesma chave e recupera o protocolo original.
   Parcelas de uma solicitação ativa ficam reservadas para evitar que outra
   operação altere a mesma conta.
6. **Acompanhamento e auditoria.** O backend recupera envios sem recibo em
   segundo plano. Depois de receber o protocolo, um job consulta o status
   assinado na Central. O horário da próxima tentativa fica no SQLite, o que
   permite retomar após reiniciar o backend. O job aplica backoff e respeita
   `Retry-After` enquanto a Central responder que a operação está pendente.
   Na confirmação, grava o status, a conta das parcelas e os eventos na mesma
   transação. Em caso de rejeição, registra o motivo e libera as parcelas
   para uma nova solicitação. A interface atualiza o histórico periodicamente.

### Bibliotecas e ferramentas

| Tecnologia | Uso no projeto | Por que foi escolhida |
| --- | --- | --- |
| Spring Boot MVC, Actuator e `RestClient` | Endpoints HTTP, checagem de saúde e chamadas à Central. | A mesma stack oferece roteamento, checagem de saúde pronta para o Compose e um cliente HTTP com timeouts configuráveis. |
| Spring JDBC, SQLite JDBC e Flyway | Repositórios SQL, banco local e migrações. | O Spring JDBC permite escrever explicitamente o SQL de reserva e idempotência. O driver SQLite dispensa um servidor de banco, e o Flyway aplica as migrações versionadas na inicialização. |
| Spring Security | Autenticação Bearer da API. | Centraliza a validação do token e entrega aos controllers a identidade que delimita o acesso aos dados de cada beneficiário. |
| Java Cryptography Architecture | Assinaturas HMAC-SHA256. | A implementação do JDK permite assinar e validar mensagens com a mesma primitiva nos dois processos Java. |
| React, TypeScript e Vite | Interface, tipagem e servidor de desenvolvimento. | Os componentes React organizam o formulário, a agenda e o histórico. O TypeScript verifica os contratos usados pela interface, e o proxy do Vite mantém as chamadas à API na mesma origem durante o desenvolvimento. |
| JUnit, AssertJ e `node:test` | Testes Java e testes de integração HTTP. | JUnit e AssertJ permitem verificar regras e persistência em Java. O executor nativo do Node reaproveita a infraestrutura do projeto para testar os dois processos Java por HTTP com bancos temporários. |
| Vitest, React Testing Library e jsdom | Testes de componentes, hooks e serviços do frontend. | O Vitest reutiliza a configuração do Vite, e a Testing Library permite testar interações com a interface em um DOM simulado pelo jsdom. |
| Docker Compose e Nginx | Execução opcional em contêineres e serviço do frontend compilado. | O Compose reúne os três serviços em um comando, com verificações de saúde e volumes. O Nginx serve os arquivos estáticos e encaminha `/api`, mantendo frontend e API na mesma origem. |

### Trade-offs considerados

| Decisão | Benefício | Custo ou limite |
| --- | --- | --- |
| SQLite separado por serviço | Facilita a execução local e mantém os estados da API e da Central independentes. | Cada arquivo aceita um escritor por vez. Um banco como PostgreSQL seria uma opção para múltiplas instâncias e maior volume de escrita. |
| Central simulada em outro processo, com o mesmo JAR | Permite reiniciar a Central sozinha e reproduzir atrasos e falhas de rede por HTTP, com um único projeto para compilar. | A execução exige dois processos Java, portas e bancos separados. O mock cobre os cenários configurados com dados fictícios. |
| Consultas periódicas com agendamento persistido | O backend recupera envios sem recibo e retoma o acompanhamento após reiniciar. | Há tráfego de consulta enquanto a operação está pendente, e a confirmação aparece após a próxima consulta. O backoff e o `Retry-After` limitam a frequência. |
| HMAC com segredo compartilhado | Permite verificar a autenticidade e a integridade das mensagens trocadas entre os serviços. | Os dois serviços precisam manter o segredo sincronizado, inclusive durante uma rotação em produção. |

### O que faria com mais tempo

- Integrar um provedor de identidade e usar HTTPS antes de disponibilizar o
  fluxo fora da demonstração local. O perfil `demo` abre o painel com dados
  fictícios. Fora desse perfil, a API exige credenciais configuradas por beneficiário.
- Tornar a consulta distribuída para múltiplas instâncias e migrar para um
  banco servidor se o volume de escrita justificar.
- Ampliar as verificações de interface com um teste de navegador e tratar
  gestão e rotação do segredo HMAC em ambiente de produção.

[Uso de IA e decisões do agente](docs/uso-de-ia.md) ·
[Referência visual da interface](docs/mockup-frontend.png)
