export type AccountType = "COMMON" | "MERCHANT";

export type TransferDirection = "SENT" | "RECEIVED";

export type TransferType = "TRANSFER" | "REFUND";

export type LedgerEntryType = "CREDIT" | "DEBIT";

export type LedgerOperationType =
  | "INITIAL_BALANCE"
  | "DEPOSIT"
  | "TRANSFER"
  | "REFUND";

export interface LedgerEntryItem {
  entryId: string;
  entryType: LedgerEntryType;
  operationType: LedgerOperationType;
  amount: number;
  balanceAfter: number;
  referenceId?: string | null;
  counterpartyName?: string | null;
  description: string;
  refundable: boolean;
  refunded: boolean;
  createdAt: string;
}

export interface SavedAccount {
  id: string;
  fullName: string;
  document: string;
  email: string;
  accountType: AccountType;
  walletId: string;
  createdAt: string;
  accessToken?: string;
}

export interface CreateUserPayload {
  fullName: string;
  document: string;
  email: string;
  password: string;
  accountType: AccountType;
  initialBalance?: number;
}

export interface LoginPayload {
  email: string;
  password: string;
}

export interface UserResponse {
  id: string;
  fullName: string;
  document: string;
  email: string;
  accountType: AccountType;
  walletId: string;
  balance: number;
  createdAt: string;
}

export interface AuthLoginResponse {
  accessToken: string;
  tokenType: string;
  expiresInSeconds: number;
  user: UserResponse;
}

export interface UserLookupResponse {
  id: string;
  fullName: string;
  maskedDocument: string;
  accountType: AccountType;
}

export interface WalletResponse {
  walletId: string;
  userId: string;
  fullName: string;
  accountType: AccountType;
  balance: number;
  updatedAt: string;
}

export interface CreateTransferPayload {
  payerId?: string;
  payeeId?: string;
  payeeKey?: string;
  amount: number;
}

export interface TransferResponse {
  transferId: string;
  payerId: string;
  payeeId: string;
  amount: number;
  status: "COMPLETED";
  type: TransferType;
  refunded: boolean;
  originalTransferId?: string | null;
  idempotencyKey: string;
  createdAt: string;
}

export interface TransferCallResult {
  data: TransferResponse;
  status: number;
  idempotentReplayed: boolean;
  idempotencyKey: string;
}

export interface TransferHistoryItem {
  transferId: string;
  direction: TransferDirection;
  type: TransferType;
  refunded: boolean;
  refundedAt?: string | null;
  originalTransferId?: string | null;
  payerId: string;
  payerName: string;
  payeeId: string;
  payeeName: string;
  amount: number;
  status: "COMPLETED";
  createdAt: string;
}

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
}

export interface FieldValidationError {
  field: string;
  message: string;
}

export interface ProblemDetail {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  instance?: string;
  errorCode?: string;
  correlationId?: string;
  retryAfterSeconds?: number;
  timestamp?: string;
  errors?: FieldValidationError[];
}
