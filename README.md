# PayFlow — Core Financeiro & Carteira Digital Distribuída

![CI](https://img.shields.io/badge/CI-GitHub_Actions_%2B_Testcontainers-E04F26?style=flat-square)
![Java 21](https://img.shields.io/badge/Java-21-111111?style=flat-square)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.4-6DB33F?style=flat-square)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-336791?style=flat-square)
![Redis](https://img.shields.io/badge/Redis-7_(Lua_Rate_Limit)-DC382D?style=flat-square)
![RabbitMQ](https://img.shields.io/badge/RabbitMQ-3.13_(Outbox_%2B_DLQ)-FF6600?style=flat-square)
![Next.js](https://img.shields.io/badge/Next.js-15_(App_Router)-000000?style=flat-square)
![RFC 7807](https://img.shields.io/badge/Errors-RFC_7807_ProblemDetail-555555?style=flat-square)

Plataforma full-stack de **carteira digital e liquidação de transferências financeiras** entre **Usuários Comuns (`COMMON`)** e **Lojistas (`MERCHANT`)**, construída com foco nos desafios reais de engenharia de sistemas financeiros: **consistência transacional**, **prevenção de race conditions e deadlocks**, **idempotência forte**, **razão contábil imutável de partidas dobradas (Double-Entry Ledger)**, **mensageria resiliente com Transactional Outbox** e **observabilidade ponta a ponta**.

---

## Arquitetura do Sistema

```mermaid
flowchart LR
    UI["Next.js 15 App\n(Conta Digital + Laboratório)"] -->|"JWT + Idempotency-Key\n+ X-Correlation-Id"| API["PayFlow API\n(Java 21 + Spring Boot 3.4)"]
    API -->|"Lua Fixed-Window\nRate Limit (429)"| REDIS[("Redis 7")]
    API -->|"SELECT FOR UPDATE\n+ Ledger + Outbox"| PG[("PostgreSQL 16\n(Flyway V1..V3)")]
    API -->|"GET /authorize"| AUTH["Autorizador Externo\n(WireMock)"]
    API -->|"AFTER_COMMIT\n+ Outbox Relay"| MQ[["RabbitMQ 3.13\nExchange"]]
    MQ --> Q["Queue:\ntransfer-completed"]
    Q -->|"X-Correlation-Id"| CONSUMER["Notification\nConsumer"]
    CONSUMER -->|"POST /notify"| NOTIF["Serviço de Notificação\n(WireMock)"]
    Q -. "Exaustão de retries" .-> DLQ["Dead-Letter Queue\n(.dlq)"]
```

---

## Decisões de Engenharia (Problema vs. Solução Adotada)

| Desafio em Sistemas Financeiros | Solução de Engenharia no PayFlow |
| :--- | :--- |
| **Race Conditions e Deadlocks** em transferências concorrentes (`RN08`) | Bloqueio pessimista (`SELECT ... FOR UPDATE`) adquirido sempre em **ordem determinística global de UUID** (`min(userA, userB)` → `max(userA, userB)`), impedindo saldo negativo e deadlocks em transferências cruzadas (`A → B` e `B → A` simultâneas), reforçado por `CHECK (balance >= 0)` no banco. |
| **Duplo Clique e Retentativas de Rede** (`RN09`) | Tabela `idempotency_records` com reserva atômica em transação isolada (`REQUIRES_NEW` com status `PROCESSING`). Chamadas concorrentes idênticas recebem `409 Conflict` em voo; após o commit, a chave transita atomicamente para `COMPLETED` e reenvios retornam a resposta original (`X-Idempotent-Replayed: true`), validando o hash `SHA-256` do payload. |
| **Problema de Dual-Write** entre Banco e Mensageria (`RN10`) | Padrão **Transactional Outbox**: o evento `outbox_events` é gravado na mesma transação `@Transactional` da transferência. A publicação no RabbitMQ ocorre em `AFTER_COMMIT` com *relay* agendado (`@Scheduled`) de contingência, retry exponencial no consumidor e **Dead-Letter Queue (DLQ)** — falhas no broker jamais revertem transferências efetivadas. |
| **Auditabilidade Contábil** e Reconciliação de Saldo | **Ledger Imutável de Partidas Dobradas (`ledger_entries`)**: tabela *append-only* (`updatable = false`) que registra cada crédito de depósito e cada par `DEBIT` / `CREDIT` em transferências e estornos junto ao `balance_after`, garantindo que `SUM(CREDIT) - SUM(DEBIT) == wallet.balance`. |
| **Estorno Seguro** sem perda de histórico | Endpoint `POST /api/v1/transfers/{id}/refund` restrito ao recebedor original (`payee`), executável **uma única vez** (garantido por lock pessimista + constraint `UNIQUE (original_transfer_id)`), gerando transação reversa (`REFUND`) e par contábil inverso sem apagar o lançamento original. |
| **Segurança contra Spoofing e Brute-Force** | Autenticação **Spring Security OAuth2 Resource Server (JWT HS256 + BCrypt)** onde o remetente efetivo (`payerId`) é extraído diretamente do `sub` do token (bloqueando falsificação de identidade com `403`), aliado a **Rate Limiting distribuído no Redis via Lua Script atômico** (`429 Too Many Requests` + `Retry-After`). |
| **Rastreamento Distribuído e Métricas** | Filtro `CorrelationIdFilter` (`X-Correlation-Id`) injetado no `MDC` dos logs, incluído nos erros RFC 7807 (`ProblemDetail`) e propagado pelo Outbox até os headers AMQP do consumidor RabbitMQ, além de métricas customizadas **Micrometer / Prometheus** (`/actuator/prometheus`). |

---

## Fluxo Transacional da Transferência

```mermaid
sequenceDiagram
    participant C as Cliente (Next.js)
    participant RL as Redis (Lua Rate Limit)
    participant API as TransferService
    participant IDEM as IdempotencyCoordinator (REQUIRES_NEW)
    participant DB as PostgreSQL (Wallets + Transfers + Ledger + Outbox)
    participant AUTH as Autorizador Externo
    participant MQ as RabbitMQ

    C->>API: POST /api/v1/transfers (JWT + Idempotency-Key + X-Correlation-Id)
    API->>RL: INCR + PEXPIRE (janela fixa por userId)
    alt Excedeu limite
        RL-->>C: 429 Too Many Requests (Retry-After)
    else Dentro do limite
        API->>IDEM: Reserva Idempotency-Key + SHA-256(payload)
        alt Já COMPLETED (mesmo hash)
            IDEM-->>C: 201 Created (X-Idempotent-Replayed: true)
        else Em PROCESSING ou hash divergente
            IDEM-->>C: 409 Conflict (ProblemDetail)
        else Nova chave reservada
            API->>DB: BEGIN TX + SELECT wallets FOR UPDATE (ordem UUID)
            API->>AUTH: GET /api/v2/authorize
            alt Autorizado
                API->>DB: Debita origem + Credita destino
                API->>DB: Insere Transfer + 2 LedgerEntries (DEBIT/CREDIT)
                API->>DB: Insere OutboxEvent (PENDING) + Marca Idempotency COMPLETED
                API->>DB: COMMIT TX
                API-)MQ: AFTER_COMMIT publica evento com X-Correlation-Id
                API-->>C: 201 Created
            else Negado / Indisponível
                API->>DB: ROLLBACK TX + Libera chave PROCESSING
                API-->>C: 422 Unprocessable Entity
            end
        end
    end
```

---

## Front-end Minimalista: Conta Digital + Modo Laboratório

A interface web em `frontend/` (**Next.js 15 App Router + React 19 + TypeScript + TailwindCSS**) adota identidade visual clean (`#FAFAFA` / `#FFFFFF` / `#E5E5E5` com destaque cirúrgico em Red-Orange `#E04F26`) dividida em duas experiências:

1. **Conta Digital (`/login`, `/cadastro`, `/conta`):**
   - Fluxo real de fintech com autenticação JWT, cópia rápida de chaves de recebimento (e-mail e CPF/CNPJ), depósito instantâneo, **transferência por chave em 2 etapas** (`GET /users/lookup` exibindo nome e documento mascarado antes da confirmação) e **Extrato Contábil (Ledger)** com saldo resultante a cada linha e botão **"Estornar"** nas transferências recebidas.
2. **Modo Laboratório (`/laboratorio`):**
   - Ambiente técnico de engenharia para criar contas *Demo Comum* e *Demo Lojista* em 1 clique, alternar carteiras rapidamente, inspecionar/regenerar o header `Idempotency-Key`, acionar o botão **"Simular duplo clique (testar idempotência)"** (com relatório detalhado das chamadas concorrentes + replay pós-commit) e validar respostas padronizadas **RFC 7807 (`ProblemDetail`)**.

---

## Como Executar Localmente

### Pré-requisitos
- **Java 21+** e **Maven 3.9+**
- **Node.js 20+** e **npm**
- **Docker** e **Docker Compose** (compatível nativamente com `amd64` e Apple Silicon `arm64`)

### 1. Subir Infraestrutura (PostgreSQL 16 + RabbitMQ 3.13 + Redis 7 + WireMock)
```bash
docker compose up -d postgres rabbitmq redis external-mocks
```

### 2. Iniciar o Back-end (Spring Boot)
```bash
mvn spring-boot:run
```
- **API Base:** http://localhost:8080/api/v1
- **Swagger UI (OpenAPI 3 com Bearer JWT):** http://localhost:8080/swagger-ui.html
- **Métricas Prometheus / Actuator:** http://localhost:8080/actuator/prometheus | http://localhost:8080/actuator/metrics
- **RabbitMQ Management:** http://localhost:15672 (`payflow` / `payflow`)

### 3. Iniciar o Front-end (Next.js)
Em outro terminal:
```bash
cd frontend
npm install
npm run dev
```
- **Aplicação Web:** http://localhost:3000

---

## Testes Automatizados & CI/CD

A suíte automatizada cobre testes unitários, validação de contratos REST/RFC 7807, testes de estresse multithread (`CyclicBarrier`/`CountDownLatch` validando ausência de saldo negativo e ausência de deadlocks) e **testes ponta a ponta com Testcontainers** subindo instâncias reais de **PostgreSQL 16**, **RabbitMQ 3.13** e **Redis 7** (executados automaticamente no GitHub Actions em [.github/workflows/ci.yml](.github/workflows/ci.yml)):

```bash
mvn test
```

---

## Referência de Endpoints

| Método | Rota | Autenticação | Descrição |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1` | Público | Status, versão e capacidades ativas da API |
| `POST` | `/api/v1/users` | Público | Cadastra usuário (`COMMON` ou `MERCHANT`) e cria carteira |
| `POST` | `/api/v1/auth/login` | Público *(Rate Limited)* | Autentica e-mail + senha (BCrypt) e emite token JWT |
| `GET` | `/api/v1/users/lookup?key=` | Bearer JWT | Busca destinatário por e-mail ou CPF/CNPJ (documento mascarado) |
| `GET` | `/api/v1/users/{id}/wallet` | Bearer JWT | Consulta saldo atual da carteira do titular |
| `POST` | `/api/v1/wallets/{userId}/deposit` | Bearer JWT | Credita depósito e registra entrada no Ledger contábil |
| `POST` | `/api/v1/transfers` | Bearer JWT *(Rate Limited)* | Realiza transferência atômica por `payeeKey` ou `payeeId` (`Idempotency-Key`) |
| `POST` | `/api/v1/transfers/{id}/refund` | Bearer JWT | Estorna transferência recebida (apenas pelo `payee`, uma única vez) |
| `GET` | `/api/v1/users/{id}/ledger` | Bearer JWT | Lista razão contábil imutável paginada (partidas dobradas + `balanceAfter`) |
| `GET` | `/api/v1/users/{id}/transfers` | Bearer JWT | Lista histórico paginado de transferências e estornos |

## Documentação Complementar
- [docs/01-spec.md](docs/01-spec.md) — Especificação de Produto e Regras de Negócio (`RN01` a `RN10`)
- [docs/02-architecture.md](docs/02-architecture.md) — Arquitetura Detalhada, Diagramas e Modelo Entidade-Relacionamento (ERD)
