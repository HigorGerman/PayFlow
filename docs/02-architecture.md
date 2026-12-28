# PayFlow — Arquitetura Técnica e Decisões de Engenharia (02-architecture.md)

## 1. Stack Tecnológica
- **Linguagem:** Java 21 (Records, Pattern Matching)
- **Framework:** Spring Boot 3.4 (Spring Web, Spring Security OAuth2 JWT, Spring Data JPA, Data Redis, Validation, AMQP, Actuator)
- **Banco de Dados:** PostgreSQL 16 + Flyway (`V1` a `V3`, incluindo Ledger Imutável de Partidas Dobradas)
- **Cache & Rate Limiting:** Redis 7 (Script Lua atômico de janela fixa para proteção de login e transferências)
- **Mensageria:** RabbitMQ 3.13 (Transactional Outbox + Exchange + Queue + Retry + Dead-Letter Queue)
- **Observabilidade:** `X-Correlation-Id` ponta a ponta (HTTP -> MDC -> Outbox -> RabbitMQ) + Micrometer / Prometheus
- **Testes & CI:** JUnit 5, Testes de Concorrência Multithread, **Testcontainers** (Postgres + RabbitMQ + Redis reais) e GitHub Actions CI
- **Front-end:** Next.js 15 (App Router), React 19, TypeScript e TailwindCSS (Conta Digital + Modo Laboratório)
- **Padronização de Erros:** RFC 7807 (`application/problem+json` via `ProblemDetail`)

---

## 2. Visão de Arquitetura

```mermaid
flowchart LR
    Client["Cliente HTTP"] --> API["PayFlow API (Spring Boot)"]
    API --> DB[("PostgreSQL 16")]
    API --> Auth["Autorizador Externo (Mock HTTP)"]
    API --> MQ[["RabbitMQ Exchange"]]
    MQ --> Queue["Queue: transfer-completed"]
    Queue --> Consumer["Notification Consumer"]
    Consumer --> Notifier["Serviço de Notificação (Mock HTTP)"]
    Queue -. "Falha após retries" .-> DLQ["DLQ: transfer-completed.dlq"]
```

---

## 3. Fluxo Transacional da Transferência (Idempotência + Concorrência + Outbox)

```mermaid
sequenceDiagram
    participant C as Cliente
    participant API as TransferService
    participant IDEM as IdempotencyCoordinator (REQUIRES_NEW)
    participant DB as PostgreSQL
    participant AUTH as Autorizador Externo
    participant OUT as Outbox / RabbitMQ

    C->>API: POST /api/v1/transfers (Idempotency-Key)
    API->>IDEM: Reservar chave + hash do payload
    alt Chave já COMPLETED (mesmo hash)
        IDEM-->>API: Retorna resposta original salva
        API-->>C: 201 Created (resposta idempotente)
    else Chave em PROCESSING ou hash divergente
        IDEM-->>C: 409 Conflict (ProblemDetail)
    else Nova chave reservada (PROCESSING)
        API->>DB: BEGIN TX
        API->>DB: SELECT wallets FOR UPDATE (ordem determinística por userId)
        API->>API: Valida RN02 (COMMON), RN03, RN04, RN05 (saldo >= valor)
        API->>AUTH: GET /api/v2/authorize
        alt Não autorizado ou indisponível
            API->>DB: ROLLBACK TX
            API->>IDEM: Libera registro PROCESSING
            API-->>C: 422 Unprocessable Entity
        else Autorizado
            API->>DB: Debita remetente + Credita destinatário
            API->>DB: Insere Transfer + OutboxEvent (PENDING)
            API->>DB: Atualiza IdempotencyRecord -> COMPLETED (com payload JSON)
            API->>DB: COMMIT TX
            API-)OUT: AFTER_COMMIT publica no RabbitMQ (fallback via Outbox Poller)
            API-->>C: 201 Created
        end
    end
```

---

## 4. Decisões-Chave de Engenharia

### 4.1. Controle de Concorrência sem Deadlocks (RN08)
- Ao transferir entre `payerId` e `payeeId`, os bloqueios pessimistas (`LockModeType.PESSIMISTIC_WRITE` -> `SELECT ... FOR UPDATE`) são adquiridos sempre em **ordem determinística de UUID** (`min(payerId, payeeId)` seguido de `max(payerId, payeeId)`).
- Isso impede:
  1. **Race conditions / Saldo negativo:** duas transferências concorrentes da mesma carteira são serializadas no lock da carteira de origem.
  2. **Deadlocks:** transferências cruzadas simultâneas (`A -> B` e `B -> A`) adquirem locks na mesma ordem global.
- Como defesa em profundidade, a tabela `wallets` também possui constraint `CHECK (balance >= 0)`.

### 4.2. Idempotência Forte (RN09)
- Tabela `idempotency_records` com `idempotency_key` (`UUID PRIMARY KEY`), `request_hash` (`SHA-256` de `payerId:payeeId:amount`), `status` (`PROCESSING` | `COMPLETED`), `response_status` e `response_body`.
- A reserva inicial ocorre em transação `REQUIRES_NEW` para visibilidade imediata entre threads concorrentes:
  - Requisições simultâneas com a mesma chave recebem `409 Conflict` enquanto a primeira está `PROCESSING`.
  - Quando a transferência principal faz commit, o registro passa atomicamente para `COMPLETED` na mesma transação.
  - Se a transferência sofrer rollback (ex.: saldo insuficiente ou autorizador negou), a reserva `PROCESSING` é removida para não bloquear futuras tentativas legítimas ou diagnóstico, e o erro correspondente (`422` / `404`) é retornado.
  - Se a mesma `Idempotency-Key` for reutilizada com payload diferente (`request_hash` divergente), a API retorna `409 Conflict`.

### 4.3. Notificação Assíncrona Resiliente com Transactional Outbox + DLQ (RN10)
- Dentro da mesma transação `@Transactional` da transferência, um registro `outbox_events` (`PENDING`) é persistido.
- Após o commit (`@TransactionalEventListener(phase = AFTER_COMMIT)`), o dispatcher tenta publicar imediatamente no RabbitMQ.
  - Se o broker estiver disponível, o evento é publicado na hora e marcado como `PUBLISHED`.
  - Se o RabbitMQ estiver temporariamente indisponível no instante do commit, a transferência **continua concluída com sucesso (`201 Created`)** e um *relay* agendado (`@Scheduled`) reprocessa os eventos `PENDING` da tabela Outbox.
- O consumidor RabbitMQ envia a notificação ao serviço externo; em caso de falha, aplica *retry* com backoff e, esgotadas as tentativas, encaminha a mensagem para a **Dead-Letter Queue (`payflow.notifications.transfer-completed.dlq`)**, jamais afetando a transferência já persistida.

---

## 5. Modelo de Dados (ERD)

```mermaid
erDiagram
    USERS ||--|| WALLETS : owns
    USERS ||--o{ TRANSFERS : sends_or_receives
    TRANSFERS ||--|| OUTBOX_EVENTS : generates

    USERS {
        uuid id PK
        varchar full_name
        varchar document UK
        varchar email UK
        varchar password_hash
        varchar account_type
        timestamptz created_at
    }

    WALLETS {
        uuid id PK
        uuid user_id FK, UK
        numeric balance
        timestamptz updated_at
    }

    TRANSFERS {
        uuid id PK
        uuid payer_id FK
        uuid payee_id FK
        numeric amount
        uuid idempotency_key UK
        varchar status
        timestamptz created_at
    }

    IDEMPOTENCY_RECORDS {
        uuid idempotency_key PK
        varchar request_hash
        varchar status
        int response_status
        text response_body
        timestamptz created_at
        timestamptz updated_at
    }

    OUTBOX_EVENTS {
        uuid id PK
        varchar aggregate_type
        uuid aggregate_id
        varchar event_type
        text payload
        varchar status
        int attempts
        timestamptz created_at
        timestamptz published_at
    }
```
