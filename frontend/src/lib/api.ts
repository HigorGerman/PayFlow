import {
  AuthLoginResponse,
  CreateTransferPayload,
  CreateUserPayload,
  FieldValidationError,
  LedgerEntryItem,
  LoginPayload,
  PageResponse,
  ProblemDetail,
  TransferCallResult,
  TransferHistoryItem,
  TransferResponse,
  UserLookupResponse,
  UserResponse,
  WalletResponse,
} from "./types";
import { generateIdempotencyKey } from "./format";

export const API_BASE_URL = (
  process.env.NEXT_PUBLIC_API_URL || "http://localhost:8080/api/v1"
).replace(/\/$/, "");

export class ApiProblemError extends Error {
  public readonly status: number;
  public readonly title: string;
  public readonly detail: string;
  public readonly errorCode?: string;
  public readonly correlationId?: string;
  public readonly retryAfterSeconds?: number;
  public readonly fieldErrors: FieldValidationError[];
  public readonly problem: ProblemDetail;

  constructor(status: number, problem: ProblemDetail) {
    const friendly = mapFriendlyProblem(status, problem);
    super(friendly.detail);
    this.name = "ApiProblemError";
    this.status = status;
    this.title = friendly.title;
    this.detail = friendly.detail;
    this.errorCode = problem.errorCode;
    this.correlationId = problem.correlationId;
    this.retryAfterSeconds = problem.retryAfterSeconds;
    this.fieldErrors = problem.errors ?? [];
    this.problem = problem;
  }
}

const ERROR_CODE_LABELS: Record<string, { title: string; hint?: string }> = {
  INVALID_CREDENTIALS: {
    title: "Credenciais inválidas",
    hint: "Verifique o e-mail e a senha informados.",
  },
  UNAUTHORIZED: {
    title: "Autenticação necessária",
    hint: "Faça login novamente para obter um token JWT válido.",
  },
  FORBIDDEN_ACCOUNT_ACCESS: {
    title: "Acesso negado à conta",
  },
  PAYER_TOKEN_MISMATCH: {
    title: "Remetente divergente do usuário autenticado",
  },
  INSUFFICIENT_BALANCE: {
    title: "Saldo insuficiente",
  },
  MERCHANT_CANNOT_TRANSFER: {
    title: "Conta Lojista não pode enviar transferências",
    hint: "Contas MERCHANT são habilitadas para recebimentos e estornos de vendas (RN02).",
  },
  SELF_TRANSFER_NOT_ALLOWED: {
    title: "Auto-transferência não permitida",
    hint: "Selecione uma carteira de destino diferente da sua própria conta (RN03).",
  },
  TRANSFER_NOT_AUTHORIZED: {
    title: "Transferência não autorizada",
    hint: "O serviço autorizador externo recusou ou está indisponível. Nenhum saldo foi alterado (RN06).",
  },
  DUPLICATE_DOCUMENT: {
    title: "CPF ou CNPJ já cadastrado",
  },
  DUPLICATE_EMAIL: {
    title: "E-mail já cadastrado",
  },
  RECIPIENT_NOT_FOUND: {
    title: "Destinatário não encontrado",
    hint: "Confira se o e-mail ou CPF/CNPJ está cadastrado no PayFlow.",
  },
  INVALID_LOOKUP_KEY: {
    title: "Chave inválida",
    hint: "Digite um e-mail válido, CPF (11 dígitos) ou CNPJ (14 dígitos).",
  },
  REFUND_ONLY_BY_PAYEE: {
    title: "Estorno não permitido",
    hint: "Apenas quem recebeu originalmente a transferência pode estorná-la.",
  },
  TRANSFER_ALREADY_REFUNDED: {
    title: "Transferência já estornada",
    hint: "Cada transferência recebida pode ser estornada apenas uma única vez.",
  },
  CANNOT_REFUND_A_REFUND: {
    title: "Operação inválida para estorno",
  },
  IDEMPOTENCY_IN_PROGRESS: {
    title: "Requisição idêntica em processamento (409)",
    hint: "Outra requisição com a mesma Idempotency-Key ainda está sendo processada.",
  },
  IDEMPOTENCY_KEY_PAYLOAD_MISMATCH: {
    title: "Conflito de Idempotency-Key",
    hint: "Esta chave já foi utilizada anteriormente com destinatário ou valor diferentes.",
  },
  MISSING_IDEMPOTENCY_KEY: {
    title: "Cabeçalho Idempotency-Key ausente",
  },
  INVALID_IDEMPOTENCY_KEY: {
    title: "Idempotency-Key inválida",
  },
  VALIDATION_ERROR: {
    title: "Verifique os dados informados",
  },
  INVALID_DOCUMENT: {
    title: "CPF ou CNPJ inválido",
    hint: "Informe 11 dígitos para CPF ou 14 dígitos para CNPJ.",
  },
  WALLET_NOT_FOUND: {
    title: "Carteira não encontrada",
  },
  USER_NOT_FOUND: {
    title: "Usuário não encontrado",
  },
  USER_OR_WALLET_NOT_FOUND: {
    title: "Destinatário ou carteira não encontrados",
  },
  ENDPOINT_NOT_FOUND: {
    title: "Rota ainda não carregada no back-end em execução",
    hint: "Pare o terminal onde o back-end está rodando (Ctrl + C) e execute 'mvn spring-boot:run' novamente para carregar os novos endpoints de Login JWT, Busca por Chave e Estorno.",
  },
  RATE_LIMIT_EXCEEDED: {
    title: "Muitas requisições em sequência (Rate Limit)",
    hint: "Proteção Redis ativa contra abuso. Aguarde alguns segundos antes de tentar novamente.",
  },
};

function mapFriendlyProblem(
  status: number,
  problem: ProblemDetail
): { title: string; detail: string } {
  const mapped = problem.errorCode ? ERROR_CODE_LABELS[problem.errorCode] : undefined;
  const title = mapped?.title || problem.title || `Erro HTTP ${status}`;
  const baseDetail =
    problem.detail || "Não foi possível concluir a solicitação. Verifique os dados e tente novamente.";
  const detail =
    mapped?.hint && !baseDetail.includes(mapped.hint)
      ? `${baseDetail} ${mapped.hint}`
      : baseDetail;
  return { title, detail };
}

function authHeader(token?: string): Record<string, string> {
  return token ? { Authorization: `Bearer ${token}` } : {};
}

async function requestJson<T>(
  path: string,
  init?: RequestInit
): Promise<{ data: T; response: Response }> {
  let response: Response;
  const correlationId = generateIdempotencyKey();
  try {
    response = await fetch(`${API_BASE_URL}${path}`, {
      ...init,
      headers: {
        "Content-Type": "application/json",
        Accept: "application/json, application/problem+json",
        "X-Correlation-Id": correlationId,
        ...(init?.headers ?? {}),
      },
    });
  } catch {
    throw new ApiProblemError(0, {
      title: "API indisponível",
      detail: `Não foi possível conectar em ${API_BASE_URL}. Certifique-se de que o back-end Spring Boot está rodando na porta 8080 (mvn spring-boot:run).`,
      errorCode: "NETWORK_ERROR",
    });
  }

  const rawText = await response.text();
  let parsedBody: unknown = null;
  if (rawText) {
    try {
      parsedBody = JSON.parse(rawText);
    } catch {
      parsedBody = null;
    }
  }

  if (!response.ok) {
    const problem: ProblemDetail =
      parsedBody && typeof parsedBody === "object"
        ? (parsedBody as ProblemDetail)
        : {
            status: response.status,
            title: `Erro ${response.status}`,
            detail: rawText || response.statusText,
          };
    throw new ApiProblemError(response.status, problem);
  }

  return { data: parsedBody as T, response };
}

export type BackendHealthState = "checking" | "online-v2" | "outdated-v1" | "offline";

export async function checkBackendStatus(): Promise<BackendHealthState> {
  try {
    const res = await fetch(`${API_BASE_URL}`, {
      method: "GET",
      headers: { Accept: "application/json" },
      cache: "no-store",
    });
    if (res.ok) {
      return "online-v2";
    }
    if (res.status === 404 || res.status === 401) {
      return "outdated-v1";
    }
    return "online-v2";
  } catch {
    return "offline";
  }
}

export async function createUser(payload: CreateUserPayload): Promise<UserResponse> {
  const { data } = await requestJson<UserResponse>("/users", {
    method: "POST",
    body: JSON.stringify(payload),
  });
  return data;
}

export async function loginUser(payload: LoginPayload): Promise<AuthLoginResponse> {
  const { data } = await requestJson<AuthLoginResponse>("/auth/login", {
    method: "POST",
    body: JSON.stringify(payload),
  });
  return data;
}

export async function lookupUserByKey(
  key: string,
  token: string
): Promise<UserLookupResponse> {
  const params = new URLSearchParams({ key: key.trim() });
  const { data } = await requestJson<UserLookupResponse>(
    `/users/lookup?${params.toString()}`,
    {
      method: "GET",
      headers: authHeader(token),
      cache: "no-store",
    }
  );
  return data;
}

export async function getWallet(userId: string, token: string): Promise<WalletResponse> {
  const { data } = await requestJson<WalletResponse>(`/users/${userId}/wallet`, {
    method: "GET",
    headers: authHeader(token),
    cache: "no-store",
  });
  return data;
}

export async function depositToWallet(
  userId: string,
  amount: number,
  token: string
): Promise<WalletResponse> {
  const { data } = await requestJson<WalletResponse>(`/wallets/${userId}/deposit`, {
    method: "POST",
    headers: authHeader(token),
    body: JSON.stringify({ amount: Number(amount.toFixed(2)) }),
  });
  return data;
}

export async function createTransfer(
  payload: CreateTransferPayload,
  idempotencyKey: string,
  token: string
): Promise<TransferCallResult> {
  const bodyPayload: Record<string, unknown> = {
    amount: Number(payload.amount.toFixed(2)),
  };
  if (payload.payerId) bodyPayload.payerId = payload.payerId;
  if (payload.payeeId) bodyPayload.payeeId = payload.payeeId;
  if (payload.payeeKey) bodyPayload.payeeKey = payload.payeeKey;

  const { data, response } = await requestJson<TransferResponse>("/transfers", {
    method: "POST",
    headers: {
      ...authHeader(token),
      "Idempotency-Key": idempotencyKey,
    },
    body: JSON.stringify(bodyPayload),
  });

  const replayedHeader = response.headers.get("X-Idempotent-Replayed");
  return {
    data,
    status: response.status,
    idempotentReplayed: replayedHeader === "true",
    idempotencyKey,
  };
}

export async function refundTransfer(
  transferId: string,
  token: string
): Promise<TransferResponse> {
  const { data } = await requestJson<TransferResponse>(
    `/transfers/${transferId}/refund`,
    {
      method: "POST",
      headers: authHeader(token),
    }
  );
  return data;
}

export async function listTransfers(
  userId: string,
  token: string,
  page = 0,
  size = 8
): Promise<PageResponse<TransferHistoryItem>> {
  const params = new URLSearchParams({
    page: String(page),
    size: String(size),
    sort: "createdAt,desc",
  });
  const { data } = await requestJson<PageResponse<TransferHistoryItem>>(
    `/users/${userId}/transfers?${params.toString()}`,
    {
      method: "GET",
      headers: authHeader(token),
      cache: "no-store",
    }
  );
  return data;
}

export async function listLedger(
  userId: string,
  token: string,
  page = 0,
  size = 8
): Promise<PageResponse<LedgerEntryItem>> {
  const params = new URLSearchParams({
    page: String(page),
    size: String(size),
    sort: "createdAt,desc",
  });
  const { data } = await requestJson<PageResponse<LedgerEntryItem>>(
    `/users/${userId}/ledger?${params.toString()}`,
    {
      method: "GET",
      headers: authHeader(token),
      cache: "no-store",
    }
  );
  return data;
}
