# Uso de IA na implementação

## Especificação e restrições

O material de entrada foi o PDF do desafio de portabilidade de convênios.
O fluxo exigido vai do opt-in do beneficiário até a confirmação assíncrona,
a atualização da conta de recebimento e a trilha de auditoria. O desafio fixou
Java e React, permitiu simular a Central e exigiu execução documentada em outra
máquina, idempotência, integridade das mensagens e tratamento de falhas.

A implementação usou React com TypeScript e Spring Boot. A candidata pediu
um mock com falhas configuráveis e optou por SQLite para permitir execução
local sem Docker. A demonstração usa dados fictícios e a publicação do código é
feita separadamente no GitHub.

## Como o agente foi usado

Foi usado o Codex no workspace do projeto como agente de código. A candidata
forneceu a especificação, escolheu tecnologias com o agente, aprovou o conceito
visual e autorizou cada etapa de implementação. O agente leu e editou arquivos
do repositório, executou comandos de build e tentou reproduzir o fluxo com
processos independentes. A revisão foi guiada pelo resultado observado em cada
fluxo e pelas decisões que a candidata precisa defender na entrevista.

| Pedido dado ao agente | Resultado que orientou a implementação |
| --- | --- |
| “Verifique o frontend e backend baseado nessas especificacoes” | Identificou que a base inicial era um scaffold e propôs a sequência de trabalho. |
| “seria bom que ele recebesse as falhas ocasionais como parametro” | Criou cenários determinísticos no mock para confirmar, rejeitar e simular perda de resposta. |
| “Gostei da imagem criada, pode fazer o frontend baseada nela.” | Usou o [mockup gerado](mockup-frontend.png) como referência para a agenda, o formulário e o histórico. |
| “ok, entao troque as configuracoes pra sqlite” | Substituiu o servidor PostgreSQL por dois arquivos SQLite independentes. Manteve o Flyway e o Compose opcional. |
| “faça a etapa 2”, “faça a etapa 3 agora” e “entao segue pro passo 4” | Conectou a interface ao opt-in e à agenda, assinou solicitações e recibos e implementou consulta de status, atualização da conta e auditoria. |
| “faça o passo 5” | Organizou a documentação, a validação automatizada do fluxo e as verificações para entrega. |

## Revisão e resultados

- A primeira resposta perdida virou um caso de teste concreto. A Central
  grava o protocolo e responde `504`. Quatro reenvios concorrentes devem
  recuperar o mesmo protocolo e deixar um único registro em cada banco.
- A interrupção da Central e o reinício do backend foram verificados em
  processos separados. O tempo da próxima tentativa sobrevive ao reinício.
- O teste de confirmação consulta o SQLite para verificar as contas gravadas.
  O cenário de rejeição verifica o motivo, a ausência da atualização e a
  liberação da parcela.
- A checagem de tipos e o build são executados no frontend. A verificação
  de integração usa a API HTTP e os bancos SQLite, sem automação visual.

Os detalhes do ambiente de execução e os comandos que permitem repetir essas
verificações estão no [README](../README.md). As escolhas de produto e de entrega
podem ser discutidas a partir dos arquivos e testes do repositório.
