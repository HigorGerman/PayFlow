# PayFlow — Especificação de Produto e Regras de Negócio (01-spec.md)

## 1. Visão Geral
O **PayFlow** é uma API REST de carteira digital e transferências financeiras entre **Usuários Comuns** e **Lojistas**, projetada com foco em consistência transacional, idempotência, controle de concorrência e processamento assíncrono de notificações.

---

## 2. Atores / Tipos de Conta
- **COMMON (Usuário Comum):** pode enviar e receber transferências.
- **MERCHANT (Lojista):** pode apenas **receber** transferências. Não pode enviar dinheiro.

---

## 3. Funcionalidades Principais (MVP)

### 3.1. Cadastro de Usuários e Carteiras
- Permite cadastrar um usuário (`COMMON` ou `MERCHANT`) com:
  - Nome completo
  - CPF ou CNPJ (único)
  - E-mail (único)
  - Senha (armazenada com hash seguro - BCrypt)
  - Tipo de conta (`COMMON` ou `MERCHANT`)
- Ao criar um usuário, uma **Carteira (`Wallet`)** é criada automaticamente com saldo inicial `0.00` (ou valor opcional apenas em ambiente de desenvolvimento/testes para facilitar demonstração).

### 3.2. Depósito na Carteira (Simulação)
- Permite adicionar saldo à carteira de um usuário (`COMMON` ou `MERCHANT`) para facilitar testes e demonstração da API.
- Valor deve ser estritamente maior que zero (`> 0`).

### 3.3. Consulta de Saldo e Extrato
- Consultar o saldo atual de uma carteira.
- Listar o histórico de transações (enviadas e recebidas) de um usuário, com paginação.

### 3.4. Transferência entre Carteiras
- Um usuário (`COMMON`) transfere um valor em `BigDecimal` para outro usuário (`COMMON` ou `MERCHANT`).
- Toda requisição de transferência **deve** enviar o cabeçalho HTTP `Idempotency-Key` (UUID).

---

## 4. Regras de Negócio (RN)

- **RN01 — Unicidade:** CPF/CNPJ e e-mail não podem se repetir entre usuários.
- **RN02 — Permissão de Envio:** Apenas contas do tipo `COMMON` podem realizar transferências. Lojistas (`MERCHANT`) recebem erro `403 Forbidden` (ou `422 Unprocessable Entity`).
- **RN03 — Auto-transferência:** Não é permitido transferir para a própria carteira (`payerId == payeeId`).
- **RN04 — Valor Positivo:** O valor da transferência deve ser maior que zero (`> 0.00`) e respeitar precisão de 2 casas decimais (`BigDecimal`).
- **RN05 — Saldo Suficiente:** O remetente deve ter saldo suficiente (`saldo >= valor`). Caso contrário, a transação é rejeitada (`422 Unprocessable Entity`).
- **RN06 — Autorizador Externo:** Antes de efetivar o débito/crédito, a API deve consultar um serviço autorizador externo (mock). Se não autorizado ou indisponível, a transferência não é concluída e nenhum saldo é alterado.
- **RN07 — Atomicidade:** Débito no remetente, crédito no destinatário e gravação da transação devem ocorrer na mesma transação de banco (`@Transactional`). Se qualquer etapa falhar, tudo sofre rollback.
- **RN08 — Concorrência:** Duas transferências simultâneas da mesma conta não podem resultar em saldo negativo (evitar *race condition*).
- **RN09 — Idempotência:** Se uma requisição chegar com uma `Idempotency-Key` já processada, a API **não** deve processar uma nova transferência; deve retornar a mesma resposta original.
- **RN10 — Notificação Assíncrona:** Após a transferência ser persistida com sucesso, um evento deve ser publicado em uma fila (RabbitMQ) para envio assíncrono de notificação ao destinatário. Falhas no envio da notificação **não** devem cancelar nem reverter a transferência.

---

## 5. Contratos da API (Endpoints)

| Método | Rota | Descrição |
| :--- | :--- | :--- |
| `POST` | `/api/v1/users` | Cadastra usuário (`COMMON` ou `MERCHANT`) e cria carteira |
| `GET` | `/api/v1/users/{id}/wallet` | Consulta saldo atual da carteira |
| `POST` | `/api/v1/wallets/{userId}/deposit` | Adiciona saldo (para testes/demo) |
| `POST` | `/api/v1/transfers` | Realiza transferência (exige header `Idempotency-Key`) |
| `GET` | `/api/v1/users/{id}/transfers` | Lista extrato de transações (paginado) |

---

## 6. Cenários de Erro e Respostas Padronizadas
A API deve retornar erros em formato JSON consistente (ex: `ProblemDetail` RFC 7807):
- `400 Bad Request`: validação de campos inválidos ou ausência do header `Idempotency-Key`.
- `404 Not Found`: usuário ou carteira não encontrados.
- `409 Conflict`: CPF/CNPJ ou e-mail já cadastrados; ou conflito de chave de idempotência em processamento.
- `422 Unprocessable Entity`: saldo insuficiente, lojista tentando enviar dinheiro, auto-transferência ou transferência negada pelo autorizador externo.
