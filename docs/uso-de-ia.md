# Uso de IA na implementação

Este documento registra como a especificação, os pedidos da candidata e os
resultados dos testes orientaram a implementação. O [README](../README.md)
reúne os comandos para executar o projeto e reproduzir as verificações.

## Especificação e restrições

O material de entrada foi o PDF do desafio de portabilidade de convênios. A
revisão usou três grupos de requisitos do enunciado:

- **Fluxo funcional.** Registrar o opt-in por beneficiário e convênio,
  consultar a agenda autorizada, selecionar parcelas elegíveis, enviar a conta
  de destino e acompanhar o protocolo até a confirmação ou rejeição.
- **Confiabilidade.** Verificar a integridade das mensagens, impedir duplicação
  em reenvios, tratar falhas e preservar o histórico de mudanças de estado.
  A atualização da conta deve ocorrer somente após a confirmação da Central.
- **Entrega.** Usar React e Java, fornecer uma Central simulada com atraso e
  falhas, documentar a execução em outra máquina e testar os cenários críticos.

A implementação usou React com TypeScript e Spring Boot. A candidata pediu
um mock com falhas configuráveis e optou por SQLite para permitir execução
local sem Docker. A demonstração usa dados fictícios e a publicação do código é
feita separadamente no GitHub.

## Ambiente de trabalho do agente

O Codex foi usado como agente de código com acesso ao repositório local. O
ambiente de trabalho do agente, ou *harness*, incluiu a conversa com os pedidos
da candidata, o PDF, o código e o histórico do Git, a referência visual e as
ferramentas para editar arquivos e executar builds e testes no Windows.

| Parte do ambiente | Como foi usada |
| --- | --- |
| Especificação e conversa | Orientaram a comparação entre o que o enunciado exigia e o que o projeto já entregava. As mensagens da candidata definiram as prioridades e as mudanças de direção. |
| Repositório e terminal | O agente inspecionou o código existente, promoveu mudanças pontuais e usou Maven, npm e o executor de testes do Node.js para verificar os resultados. |
| Central e bancos temporários | Os testes HTTP iniciaram a API e o mock como processos separados, em portas livres. O SQLite de teste foi consultado para conferir gravações, chaves e transições. |
| Chrome | A revisão percorreu o painel com dados fictícios em desktop e celular. Um teste de navegador com processos e bancos temporários reproduziu o aviso de timeout e a recuperação no histórico. |

A candidata forneceu a especificação, aprovou a referência visual, pediu a troca
para SQLite e simplificou o acesso para a apresentação. O agente propôs a
separação do código, implementou as mudanças autorizadas e verificou os efeitos
observáveis. Decisões como a abertura direta da demonstração e a organização de
`servico/`, `componentes/` e do CSS vieram de pedidos da candidata. O acesso à
rede para resolver dependências e a execução local do Chrome passaram por
aprovação quando o ambiente exigiu.

## Pedidos e mudanças orientadas pela revisão

| Pedido dado ao agente | Resultado que orientou a implementação |
| --- | --- |
| “Verifique o frontend e backend baseado nessas especificacoes” | Identificou que a base inicial era um scaffold e propôs a sequência de trabalho. |
| “seria bom que ele recebesse as falhas ocasionais como parametro” | Criou cenários determinísticos no mock para confirmar, rejeitar e simular perda de resposta. |
| “Gostei da imagem criada, pode fazer o frontend baseada nela.” | Usou o [mockup gerado](mockup-frontend.png) como referência para a agenda, o formulário e o histórico. |
| “ok, entao troque as configuracoes pra sqlite” | Substituiu o servidor PostgreSQL por dois arquivos SQLite independentes. Manteve o Flyway e o Compose opcional. |
| “faça a etapa 2”, “faça a etapa 3 agora” e “entao segue pro passo 4” | Conectou a interface ao opt-in e à agenda, assinou solicitações e recibos e implementou consulta de status, atualização da conta e auditoria. |
| “faça o passo 5” | Organizou a documentação, a validação automatizada do fluxo e as verificações para entrega. |
| “verifique se o backennd esta bem estruturado” e “pode fazer as melhorias” | A revisão encontrou consultas SQL e integração HTTP no controller de portabilidade. A implementação separou a orquestração em um serviço, concentrou a assinatura no cliente HTTP e automatizou a recuperação de envios sem recibo. |
| “nao gostei disso desse jeito, na hora da demonstracao sera um problema” | Abriu o painel diretamente no perfil `demo`, com dados fictícios e banco dedicado. O modo protegido mantém o controle de acesso. O fluxo foi verificado no navegador. |
| “verifique boas praticas de frontend e arrume o projeto” | Separou componentes, estilos, lógica de estado e serviços HTTP. O fluxo foi repetido no Chrome em tamanhos de desktop e celular. |
| “crie testes unitarios no frontend” | Adicionou testes de componentes, estado e serviços com a API simulada e incluiu a suíte na validação contínua. |
| “ok, leia o documento novamente” | A leitura das quatro páginas identificou dois pontos concretos na integração. O HMAC cobria a portabilidade, mas ainda precisava chegar ao opt-in e à agenda. O teste de perda de resposta usava um `504` emitido pelo mock, então foi acrescentado um cenário que atinge o timeout do cliente. |
| “faça as alteraçoes que julgar necessarias” | Aplicou as mudanças na rota usada pelo painel e diferenciou timeout, indisponibilidade e resposta inesperada nas mensagens da interface. |

## Decisões arquiteturais e trade-offs

| Decisão | Motivo e consequência |
| --- | --- |
| Dois processos Java a partir do mesmo projeto | A API usa HTTP para chamar a Central simulada. Isso permite interromper ou reiniciar a Central separadamente e testar falhas reais de comunicação. Um único projeto simplifica a distribuição do desafio. |
| SQLite e Flyway | A execução local dispensa a instalação de um servidor de banco. Migrar o esquema com Flyway torna o arranque previsível. O SQLite permite um escritor por vez por arquivo, o que atende à escala da demonstração. |
| Recuperação assíncrona com estado persistido | O backend salva o pedido e a chave antes do envio. Se o recibo se perder, reenvia o mesmo pedido com a mesma chave. Depois de obter o protocolo, consulta o status com backoff e considera `Retry-After` quando a Central responde `PENDENTE`. O agendamento sobrevive a um reinício. |
| Idempotência no backend e na Central | A mesma chave reaproveita o recibo original. Um hash do conteúdo permite rejeitar o reaproveitamento da chave com outro pedido. As parcelas de uma operação ativa ficam reservadas até a conclusão. |
| HMAC-SHA256 no tráfego com a Central | O opt-in e a agenda vinculam requisição e resposta pelo identificador da chamada. O HMAC da agenda cobre beneficiário e convênio e o da resposta cobre o status HTTP e o corpo. A portabilidade vincula envio e recibo à chave e a consulta ao protocolo. O segredo compartilhado atende à simulação e exige gestão própria em produção. |
| Perfil `demo` com banco separado | A apresentação abre com `BEN-001` e permite trocar para `BEN-002` na interface. Fora do perfil `demo`, o token restringe o acesso ao beneficiário correspondente. O modo de demonstração é destinado a dados fictícios. |
| Frontend dividido em componentes, hooks e serviços | `App.tsx` escolhe a tela. Os componentes exibem dados e capturam interações, os hooks controlam o estado e a pasta `servico/` reúne as chamadas HTTP. Os estilos ficam junto dos componentes em arquivos `.module.css`. |

## Como as verificações mudaram a implementação

**Recibo perdido.** A primeira abordagem dependia de o usuário repetir o envio.
O problema ficou claro ao simular uma Central que grava a operação e só depois
perde ou atrasa o recibo. Como a ausência de resposta é ambígua, o backend passou
a recuperar o protocolo sozinho com o corpo e a chave gravados. O teste final
configura a Central para atrasar o primeiro recibo por seis segundos, além do
limite de três segundos do cliente. Ele verifica o `504`, reinicia o backend,
aguarda a recuperação e confere que os dois bancos mantêm um registro cada.

**Integridade.** A revisão do enunciado levou a estender a assinatura ao opt-in
e à agenda. Os testes alteram o corpo de uma resposta, o convênio de uma
requisição e o status HTTP de um recibo de autorização. As mensagens alteradas
são recusadas. Um `403` assinado pela Central preserva o significado de agenda
sem opt-in quando chega ao frontend.

**Demonstração e interface.** A primeira versão do acesso exigia copiar um token.
O feedback da candidata levou a um perfil de demonstração que abre diretamente
no painel. Quando a interface ficou concentrada em `App.tsx`, a candidata pediu
a separação explícita dos serviços, componentes e estilos. A revisão no Chrome
exercitou o opt-in, a seleção de parcelas, o total, o envio, o histórico e a
troca de beneficiário após essas alterações.

## Evidências de validação

Na última bateria local, passaram **8 testes Java**, **25 testes do frontend** e
**6 cenários de integração HTTP**. A tabela indica o que cada verificação mede.

| Verificação | O que foi observado | Referência |
| --- | --- | --- |
| Testes Java | Inicialização do Spring, migração de registros anteriores, opt-in por convênio, protocolo persistido e verificação de integridade. | [Testes Java](../backend/src/test/java/com/teste_cielo/backend/) |
| Testes do frontend | Controles acessíveis, sessão de demonstração, soma de parcelas, reaproveitamento da chave, mensagens de erro e cancelamento da consulta ao sair do histórico. | [Componentes](../frontend/src/componentes/), [hooks](../frontend/src/hooks/) e [serviço HTTP](../frontend/src/servico/requisicoes.test.ts) |
| Integração HTTP | Isolamento de beneficiários, timeout do cliente, recuperação após reinício, concorrência, atualização da conta após confirmação e rejeição com liberação da parcela. As verificações de persistência consultam o SQLite de teste. | [Suíte de integração](../scripts/teste-integracao.mjs) |
| Revisão no Chrome | O painel abriu sem entrada manual de token no perfil `demo`. No cenário de atraso, a interface exibiu o aviso de timeout, registrou o `504` no histórico e depois mostrou a confirmação, sem reenvio manual. | [Roteiro de demonstração](../README.md#executar-a-partir-de-um-clone) |

Os comandos reproduzíveis estão no [README](../README.md#testes-e-validação).
O [workflow do GitHub Actions](../.github/workflows/validacao.yml) configura os
builds, os testes unitários e a integração HTTP em Windows e Linux. A revisão no
Chrome foi uma verificação local adicional.
