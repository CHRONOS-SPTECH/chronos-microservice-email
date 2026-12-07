# chronos-microservice-email
Repositório sobre o Microserviço de e-mail

| Repositório | Conteúdo |
| --- | --- |
| `chronos-platform-back` | API (Java 21 e Spring Boot) e script do banco de dados, na pasta `database` |
| `chronos-platform-web` | Aplicação web (React) |
| `chronos-microservice-email` | Serviço de envio de e-mails (opcional) |

---

## Manual de Instalação

### 1. Pré-requisitos

- [JDK 21](https://adoptium.net/)
- [Node.js 20](https://nodejs.org/) ou superior
- [MySQL 8](https://dev.mysql.com/downloads/mysql/)
- [Git](https://git-scm.com/)
- [Docker](https://www.docker.com/) (apenas para o serviço de e-mail)

### 2. Baixar o código

```bash
git clone https://github.com/CHRONOS-SPTECH/chronos-platform-back.git
git clone https://github.com/CHRONOS-SPTECH/chronos-platform-web.git
git clone https://github.com/CHRONOS-SPTECH/chronos-microservice-email.git
```

### 3. Criar o banco de dados

Execute o script, que cria o banco `chronos_db` com as tabelas e os dados de configuração:

```bash
mysql -u root -p < chronos-platform-back/database/chronos_db.sql
```

No Windows (PowerShell): `Get-Content .\chronos-platform-back\database\chronos_db.sql | mysql -u root -p`. Também é possível executar o arquivo pelo MySQL Workbench.

### 4. Iniciar a API

Defina as variáveis de ambiente e inicie a API na pasta `chronos-platform-back/tech`:

| Variável | Descrição |
| --- | --- |
| `DB_USERNAME` / `DB_PASSWORD` | Usuário e senha do MySQL |
| `JWT_SECRET` | Chave dos tokens de login, com pelo menos 32 caracteres aleatórios |
| `CRYPTO_ENCRYPTION_KEY` | Chave de criptografia da biometria. Defina antes de cadastrar dados reais e não altere depois |

Windows (PowerShell):

```powershell
cd chronos-platform-back\tech
$env:DB_USERNAME = "usuario"; $env:DB_PASSWORD = "senha"; $env:JWT_SECRET = "chave-com-pelo-menos-32-caracteres"
.\mvnw.cmd spring-boot:run
```

Linux ou macOS:

```bash
cd chronos-platform-back/tech
export DB_USERNAME=usuario DB_PASSWORD=senha JWT_SECRET=chave-com-pelo-menos-32-caracteres
./mvnw spring-boot:run
```

A API fica disponível em `http://localhost:8080`, com a documentação em `http://localhost:8080/swagger-ui.html`.

### 5. Criar o primeiro usuário

O banco começa sem usuários. Crie o Administrador pelo Swagger, em `POST /auth/register`:

```json
{
  "pessoa": {
    "nome": "Nome do Administrador",
    "email": "admin@instituicao.org",
    "telefone": "11999990000",
    "tipo_vinculo_id": 4
  },
  "email_login": "admin@instituicao.org",
  "senha": "SenhaForte123"
}
```

Os demais usuários são cadastrados pelo Administrador, dentro do sistema.

### 6. Iniciar a aplicação web

Na pasta `chronos-platform-web`:

```bash
cp .env.example .env
npm install
npm run dev
```

No Windows, use `Copy-Item .env.example .env` no lugar do `cp`. Acesse `http://localhost:5173`. Se a API estiver em outro endereço, ajuste `VITE_API_TARGET` no arquivo `.env`.

Para produção, `npm run build` gera os arquivos na pasta `dist`. Configure o servidor web para encaminhar as requisições `/api/*` para a API, sem o prefixo `/api`.

### 7. Serviço de e-mail (opcional)

O microserviço consome solicitações de envio do RabbitMQ e envia os e-mails via SMTP. Na raiz do repositório, prepare as configurações locais e inicie RabbitMQ e MailDev:

```powershell
Copy-Item .env.example .env
docker compose up -d rabbitmq maildev
```

O `.env` configura os containers do Compose. O Spring Boot não carrega esse arquivo automaticamente; defina as variáveis no terminal onde iniciará o serviço. No PowerShell:

```powershell
$env:RABBITMQ_HOST = "localhost"
$env:RABBITMQ_PORT = "5672"
$env:RABBITMQ_USERNAME = "guest"
$env:RABBITMQ_PASSWORD = "guest"
$env:SPRING_MAIL_HOST = "localhost"
$env:SPRING_MAIL_PORT = "1025"
$env:SPRING_MAIL_USERNAME = ""
$env:SPRING_MAIL_PASSWORD = ""
$env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH = "false"
$env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE = "false"
$env:SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED = "false"
$env:SPRING_DATASOURCE_URL = "jdbc:mysql://localhost:3306/msemail?createDatabaseIfNotExist=true"
$env:SPRING_DATASOURCE_USERNAME = "root"
$env:SPRING_DATASOURCE_PASSWORD = "senha-do-mysql"
.\mvnw.cmd spring-boot:run
```

Linux ou macOS: defina as mesmas variáveis com `export` e inicie com `./mvnw spring-boot:run`.

RabbitMQ usa `localhost:5672` (painel em `http://localhost:15672`) e MailDev usa SMTP em `localhost:1025` (caixa de entrada em `http://localhost:1080`). Configure banco e credenciais apenas por variáveis de ambiente, não no `application.properties`.

O backend publica uma mensagem por destinatário no exchange e routing key configurados (padrões: `email.exchange` e `email.send`). O microserviço consome a fila `email.send.queue`; também declara a topologia de consumo e a DLQ. SMTP aceita `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD` e `SMTP_FROM`; também mantém compatibilidade com os nomes legados `SPRING_MAIL_*` e `EMAIL_FROM`. Quando `SMTP_FROM`/`EMAIL_FROM` estiver definido, esse remetente configurado prevalece sobre o `from` da mensagem; sem ele, o campo do contrato é usado. O backend deve publicar uma mensagem JSON no formato:

```json
{
  "messageId": "f47ac10b-58cc-4372-a567-0e02b2c3d479",
  "ownerRef": "evento-123",
  "from": "remetente@dominio.com",
  "to": "destinatario@dominio.com",
  "subject": "Novo evento: título",
  "body": "<html><body><h1>Novo evento</h1></body></html>"
}
```

O campo `body` é enviado como HTML. O `messageId` é obrigatório e deve ser um UUID. Mensagens inválidas ou que reutilizem um `messageId` já associado a outro conteúdo são encaminhadas para a DLQ. O microserviço não expõe endpoint HTTP para criar ou publicar solicitações de envio.

### Execução em Docker e integração com o Compose principal

O Dockerfile de produção fica na raiz deste repositório. No projeto de implantação, use o repositório como contexto de build (ajuste o caminho relativo conforme a organização dos diretórios):

```bash
docker build -t chronos-email:latest -f microservico-email/Dockerfile microservico-email
```

O estágio final usa Eclipse Temurin JRE 21, roda como UID 10001, limita o heap a 65% da memória do container e inicia a aplicação com o perfil `prod`. O serviço oferece `GET /actuator/health` na porta interna 8081, expondo somente o status. A imagem executa esse endpoint em seu próprio Docker HEALTHCHECK, sem publicar a porta. O estado também pode ser acompanhado pelos logs de inicialização/conexão/consumo e pela contagem de consumidores da fila `email.send.queue` no RabbitMQ.

No Compose principal, conecte o serviço à mesma rede privada do RabbitMQ, backend e banco. Configure o RabbitMQ como saudável antes da inicialização (e MySQL conforme o ambiente); o Spring AMQP também tentará restabelecer conexões interrompidas. Exemplo de integração, com placeholders que devem apontar para os nomes reais no Compose:

```yaml
email-service:
  build:
    context: ./microservico-email
    dockerfile: Dockerfile
  container_name: chronos-email
  restart: unless-stopped
  stop_grace_period: 40s
  environment:
    SPRING_PROFILES_ACTIVE: prod
    SPRING_DATASOURCE_URL: jdbc:mysql://mysql:3306/msemail?createDatabaseIfNotExist=true
    SPRING_DATASOURCE_USERNAME: ${EMAIL_DB_USERNAME}
    SPRING_DATASOURCE_PASSWORD: ${EMAIL_DB_PASSWORD}
    SPRING_RABBITMQ_HOST: rabbitmq
    SPRING_RABBITMQ_PORT: 5672
    SPRING_RABBITMQ_USERNAME: ${RABBITMQ_USERNAME}
    SPRING_RABBITMQ_PASSWORD: ${RABBITMQ_PASSWORD}
    SMTP_HOST: ${SPRING_MAIL_HOST}
    SMTP_PORT: ${SPRING_MAIL_PORT:-587}
    SMTP_USERNAME: ${SPRING_MAIL_USERNAME}
    SMTP_PASSWORD: ${SPRING_MAIL_PASSWORD}
    EMAIL_FROM: ${EMAIL_FROM}
  depends_on:
    rabbitmq:
      condition: service_healthy
    mysql:
      condition: service_started
  networks:
    - chronos-network
```

O serviço declara a topologia durável usada pelo consumidor: exchange direct `email.exchange`, fila `email.send.queue`, routing key `email.send`, fila de espera `email.send.processing-retry.queue`, exchange de mensagens mortas `email.dlx` e fila `email.send.dlq`. A fila de espera mantém mensagens pelo período definido em `EMAIL_PROCESSING_TIMEOUT` (padrão: dois minutos) e então as devolve à fila principal. Esse mesmo período define quando um registro `PROCESSING` é considerado abandonado. Se uma cópia chegar enquanto o mesmo `messageId` ainda estiver em processamento, o consumidor a agenda nessa fila e confirma a entrega atual somente após confirmação de publicação pelo broker. O produtor backend deve usar os nomes do exchange e da fila principal e o contrato JSON já descrito acima. A aplicação usa acknowledgment automático do Spring: o ACK ocorre quando o método do consumidor termina. Falhas transitórias, inclusive SMTP, recebem até quatro tentativas totais com espera crescente e depois são rejeitadas sem requeue para a DLQ. Mensagens inválidas e reutilizações de `messageId` com conteúdo divergente também vão para a DLQ. O `messageId` é salvo com índice único e a linha passa por `PROCESSING`, `SENT` ou `ERROR`: duplicatas idênticas já enviadas são ACKadas sem novo envio; falhas podem ser tentadas novamente. SMTP não oferece idempotência nem confirmação transacional: uma queda durante a entrega pode ainda produzir incerteza ou duplicidade na retomada.

#### Variáveis do perfil `prod`

O perfil exige configuração explícita de banco (`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`), host/remetente SMTP e credenciais do broker. Aceita `SPRING_RABBITMQ_HOST`, `SPRING_RABBITMQ_PORT`, `SPRING_RABBITMQ_USERNAME` e `SPRING_RABBITMQ_PASSWORD`, além do legado `RABBITMQ_*`. SMTP aceita `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_FROM` e mantém `SPRING_MAIL_*`/`EMAIL_FROM`. O host do RabbitMQ assume `rabbitmq` e a porta `5672`; usuário e senha devem ser próprios da implantação, nunca `guest/guest`. A porta SMTP padrão é `587`; autenticação e STARTTLS ficam ativos por padrão. Para relay sem autenticação, defina `SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH=false`; usuário e senha podem então ficar vazios. Os timeouts SMTP são de 10 segundos. Credenciais devem ser injetadas pelo ambiente seguro de deploy/secret manager, sem commit no `.env`.

O `.env.example` documenta valores apenas para desenvolvimento local. `ddl-auto=update` adiciona a coluna nullable `message_id` e seu índice único à tabela existente, sem apagar linhas ou dados. A coluna `text` agora usa `MEDIUMTEXT` para aceitar corpos maiores; antes do deploy em bancos existentes, faça backup e confirme/aplique `ALTER TABLE TB_EMAIL MODIFY COLUMN \`text\` MEDIUMTEXT NULL;` (ajuste a nulabilidade conforme o schema atual). Revise as mudanças de schema antes do deploy. Depois de alinhar o schema, considere `ddl-auto=validate` e migrações SQL versionadas. O `.env` real está ignorado pelo Git e pelo contexto Docker. No Compose de produção, não publique portas do RabbitMQ nem do serviço de e-mail em interfaces públicas; ambos devem permanecer na rede privada. Para subir manualmente em uma EC2 já preparada, faça o build no host ou publique a imagem em um registry privado, defina as variáveis acima e use `docker compose up -d email-service`. A política `unless-stopped` permite o retorno após reinicialização do Docker/EC2; valide com `docker compose logs -f email-service` e confira o consumidor na fila no broker.

Os testes existentes podem ser executados localmente com `./mvnw test` (Windows: `./mvnw.cmd test`). O teste de contexto usa H2 em memória; os testes de consumo RabbitMQ e envio SMTP ainda exigem serviços de integração e não são simulados pela suíte unitária.

---

## Manual do Usuário

### Acesso

1. Abra o endereço do Chronos no navegador, no computador ou no celular.
2. Informe e-mail e senha e clique em **Entrar no Sistema**.
3. Escolha o perfil com que deseja trabalhar. Quem tem mais de uma função vê um cartão para cada perfil.

A sessão expira após 24 horas. A recuperação de senha ainda não está ativa: peça ao Administrador para redefini-la. O botão azul à direita da tela abre a tradução para Libras (VLibras).

### Instrutor

- **Fazer a chamada:** clique em **Marcar Presença** na página inicial ou em **Chamada do dia** no menu. Confira a turma e o horário, ligue o botão dos alunos presentes e clique em **Salvar Chamada**.
- **Minha Agenda:** mostra as aulas que você conduz.
- A página inicial também exibe o cronograma do dia e os próximos eventos.

### Secretária

- **Página inicial:** atalhos para novo aluno, nova turma e cronograma, além das aulas do dia e das pendências.
- **Alunos:** cadastre em **+ Novo Aluno**. Nome, e-mail, telefone e vínculo são obrigatórios; o CPF tem 11 números, sem pontos ou traço. Use os ícones da coluna **Ações** para ver, editar ou excluir.
- **Turmas:** crie em **+ Nova Turma** e use **Ver alunos** para consultar os matriculados.
- **Eventos:** cadastre título, data, horário e local; os eventos podem ser filtrados por situação.
- **Cronograma de Aulas:** calendário por mês ou semana, com filtros por turma e instrutor. O botão **Pendências** lista as aulas sem data, que precisam ser agendadas.
- **Gestão de Aulas:** lista todas as aulas. O botão **Importar Carga de Aulas** recebe uma planilha Excel (formato abaixo).
- **Dashboard:** indicadores de membros, instrutores, gênero e faixa etária.

**Planilha de importação:** as duas primeiras linhas são de cabeçalho e as aulas começam na linha 3. Cada dia ocupa um bloco de 6 colunas a partir da coluna B, nesta ordem: data (dd/mm/aaaa), horário (hh:mm), turma, tema da aula, professor e uma coluna vazia. Turma, tema e professor devem estar escritos exatamente como no cadastro. Aulas com conflito de horário entram sem data e aparecem em **Pendências**.

### Administrador

Tem acesso à dashboard, a alunos, turmas e eventos e a **Controle de Acesso > Usuários**, onde cadastra, edita e exclui os usuários e define o perfil de cada um.

---

## Problemas comuns

| Problema | Solução |
| --- | --- |
| A API não inicia por falta de `DB_USERNAME`, `DB_PASSWORD` ou `JWT_SECRET` | Defina as variáveis no mesmo terminal em que executa o `mvnw` |
| Erro de tabela ou coluna ausente ao iniciar a API | Crie o banco novamente com o script `chronos_db.sql` |
| Serviço não consome mensagens | Confira se RabbitMQ está acessível e se exchange, fila e routing key do produtor correspondem à configuração do serviço |
| Login falha com erro de rede | Verifique se a API está rodando e se `VITE_API_TARGET` aponta para ela |
| Nenhum perfil aparece após o login | Peça ao Administrador para atribuir um perfil ao usuário |
| A importação recusa linhas | Confira os nomes de turma, tema e professor e os formatos de data e hora |
