# Arquitetura Clean Architecture

Este microserviço consome solicitações de envio e envia/registra e-mails. A organização segue a Clean Architecture: as regras de negócio ficam no centro e não conhecem RabbitMQ, Spring, SMTP ou JPA.

## Regra de dependência

As dependências de código sempre apontam para dentro:

```text
Adapters e Infrastructure  ->  Application  ->  Domain
```

- `domain` não depende de nenhuma outra camada.
- `application` depende apenas de `domain`.
- `adapter` depende de `application` e `domain` para traduzir tecnologias externas.
- `infrastructure` conecta as implementações concretas às portas da aplicação.

## Estrutura de pastas

```text
email/
├── pom.xml
├── mvnw
├── mvnw.cmd
├── ARCHITECTURE.md
└── src/
    ├── main/
    │   ├── java/com/microservico/email/
    │   │   ├── EmailApplication.java
    │   │   ├── domain/
    │   │   │   └── model/
    │   │   │       ├── Email.java
    │   │   │       └── EmailStatus.java
    │   │   ├── application/
    │   │   │   ├── exception/
    │   │   │   │   └── EmailDeliveryException.java
    │   │   │   ├── port/
    │   │   │   │   ├── in/
    │   │   │   │   │   ├── SendEmailCommand.java
    │   │   │   │   │   └── SendEmailUseCase.java
    │   │   │   │   └── out/
    │   │   │   │       ├── EmailDeliveryGateway.java
    │   │   │   │       └── EmailRepository.java
    │   │   │   └── service/
    │   │   │       └── SendEmailService.java
    │   │   ├── adapter/
    │   │   │   ├── in/messaging/rabbitmq/
    │   │   │   │   └── SendEmailMessageConsumer.java
    │   │   │   ├── messaging/rabbitmq/
    │   │   │   │   └── SendEmailMessage.java
    │   │   │   └── out/
    │   │   │       ├── mail/
    │   │   │       │   └── SmtpEmailDeliveryGateway.java
    │   │   │       └── persistence/
    │   │   │           ├── EmailEntity.java
    │   │   │           ├── JpaEmailRepository.java
    │   │   │           └── SpringDataEmailRepository.java
    │   │   └── infrastructure/
    │   │       └── config/
    │   │           └── ApplicationConfiguration.java
    │   └── resources/
    │       └── application.properties
    └── test/java/com/microservico/email/
        ├── EmailApplicationTests.java
        └── application/service/
            └── SendEmailServiceTest.java
```

## Camadas e arquivos

### Domain

Contém o vocabulário e o estado do negócio. Não possui anotações de Spring, JPA ou validações HTTP.

| Arquivo | Responsabilidade |
| --- | --- |
| `domain/model/Email.java` | Entidade de domínio. Cria um e-mail, registra êxito (`markAsSent`) ou falha (`markAsError`) e expõe seus dados. |
| `domain/model/EmailStatus.java` | Estados possíveis do processamento: `PROCESSING`, `SENT` e `ERROR`. |

### Application

Contém o caso de uso e os contratos que ele precisa para conversar com o exterior.

| Arquivo | Responsabilidade |
| --- | --- |
| `application/port/in/SendEmailCommand.java` | Dados de entrada independentes de HTTP. |
| `application/port/in/SendEmailUseCase.java` | Porta de entrada do caso de uso: `execute(command)`. |
| `application/service/SendEmailService.java` | Implementa o fluxo de enviar, definir status e salvar o e-mail. Não conhece SMTP nem JPA. |
| `application/port/out/EmailDeliveryGateway.java` | Contrato para qualquer tecnologia capaz de entregar um e-mail. |
| `application/port/out/EmailRepository.java` | Contrato para salvar o histórico de envio. |
| `application/exception/EmailDeliveryException.java` | Falha padronizada que um adaptador de envio informa ao caso de uso. |

### Adapter de entrada

Traduz mensagens RabbitMQ para os contratos da aplicação.

| Arquivo | Responsabilidade |
| --- | --- |
| `adapter/in/messaging/rabbitmq/SendEmailMessageConsumer.java` | Consome eventos da fila, valida o conteúdo e chama `SendEmailUseCase`. |

### Adapters de saída

Implementam as portas de saída usando ferramentas externas.

| Arquivo | Responsabilidade |
| --- | --- |
| `adapter/out/mail/SmtpEmailDeliveryGateway.java` | Implementa `EmailDeliveryGateway` com `JavaMailSender` e converte `MailException` para `EmailDeliveryException`. |
| `adapter/out/persistence/EmailEntity.java` | Entidade JPA da tabela `TB_EMAIL`. É separada de `domain/model/Email.java` para que o domínio não dependa de JPA. |
| `adapter/out/persistence/SpringDataEmailRepository.java` | Repositório técnico do Spring Data JPA. |
| `adapter/out/persistence/JpaEmailRepository.java` | Implementa a porta `EmailRepository`; transforma `Email` em `EmailEntity` e vice-versa. |

### Infrastructure

É a borda de composição da aplicação.

| Arquivo | Responsabilidade |
| --- | --- |
| `infrastructure/config/ApplicationConfiguration.java` | Cria e conecta os beans: relógio, gateway SMTP, repositório JPA e caso de uso. Esta é a única parte que decide quais implementações concretas serão usadas. |
| `infrastructure/config/RabbitMqConfiguration.java` | Declara exchange, fila durável, bindings e fila de mensagens rejeitadas. A configuração só é ativada quando RabbitMQ está habilitado. |
| `EmailApplication.java` | Inicializa o Spring Boot. |
| `resources/application.properties` | Configura conexão com banco, RabbitMQ e servidor SMTP. Não deve conter segredos reais versionados. |

## Fluxo de envio

```text
RabbitMQ: email.exchange → email.send.queue
        │ mensagem JSON validada
        ▼
SendEmailMessageConsumer → SendEmailUseCase / SendEmailService
        │
        ├── EmailDeliveryGateway → SmtpEmailDeliveryGateway → SMTP
        │
        ├── Email marca SENT ou ERROR
        │
        └── EmailRepository → JpaEmailRepository → Spring Data JPA → TB_EMAIL
```

O serviço reserva `messageId` com restrição única e persiste `PROCESSING` antes do SMTP. Em sucesso, atualiza para `SENT` e registra o horário após o retorno do gateway de entrega. Falhas SMTP atualizam para `ERROR`, registrando o horário da falha, e propagam a exceção para as tentativas limitadas do listener. O campo de horário também marca o início do processamento enquanto o status é `PROCESSING`; esse horário é usado para identificar registros abandonados. O estado `ERROR` pode ser reivindicado atomicamente por uma tentativa posterior; registros `PROCESSING` sem atualização por dois minutos podem ser retomados.

## Consumo de mensagens RabbitMQ

O microserviço atua somente como consumidor: não expõe endpoints para solicitar envios nem publica mensagens na fila principal. O sistema produtor publica uma mensagem JSON com `messageId`, `ownerRef`, `from`, `to`, `subject` e `body`. O consumidor valida o conteúdo e chama `SendEmailUseCase`; mensagens malformadas ou rejeitadas vão para `email.send.dlq` sem requeue infinito. A reutilização de um `messageId` com remetente, destinatário, referência, assunto ou corpo diferentes também é rejeitada para a DLQ. A topologia (exchange, fila, binding, fila de espera e DLQ) é declarada pelo serviço. Se outra entrega idêntica com o mesmo `messageId` chegar enquanto o registro está em processamento, o consumidor a encaminha para a fila de espera e confirma a entrega atual após receber a confirmação de publicação do broker. O TTL da fila e o prazo para considerar um registro abandonado usam `EMAIL_PROCESSING_TIMEOUT` (padrão de dois minutos). Após o TTL, a fila de espera devolve a mensagem à fila principal; o caso de uso então ignora uma mensagem já enviada ou reivindica um processamento abandonado.

A integração é habilitada por padrão (`EMAIL_RABBITMQ_ENABLED=true`); configure `SPRING_RABBITMQ_HOST`, `SPRING_RABBITMQ_PORT`, `SPRING_RABBITMQ_USERNAME` e `SPRING_RABBITMQ_PASSWORD`. Os aliases `RABBITMQ_*` permanecem aceitos. Falhas transitórias recebem até quatro tentativas totais com espera crescente; mensagens ainda não processadas vão para a DLQ. As credenciais `guest` do padrão local não devem ser usadas em produção; restrinja o acesso ao broker e configure TLS na infraestrutura de produção.

O banco deduplica `messageId` já processados, rejeita conteúdo divergente para uma chave já existente e impede o envio simultâneo de duplicatas idênticas. O SMTP não participa da transação do banco: uma queda após o servidor SMTP aceitar a mensagem e antes de persistir `SENT` pode ocasionar novo envio quando o processamento abandonado for retomado. Não há garantia absoluta de exatamente uma vez.

## Testes

| Arquivo | Escopo |
| --- | --- |
| `application/service/SendEmailServiceTest.java` | Testa o caso de uso sem subir Spring, banco ou SMTP: cenário de envio e cenário de falha. |
| `EmailApplicationTests.java` | Verifica que o contexto Spring consegue ser carregado. |

## Como estender

- Para usar outro provedor de e-mail, implemente `EmailDeliveryGateway` e troque o bean em `ApplicationConfiguration`.
- Para consumir outro tipo de fila, implemente um novo adaptador de entrada que chame `SendEmailUseCase`.
- Para trocar MySQL por outro banco, implemente `EmailRepository` com o mecanismo desejado.
