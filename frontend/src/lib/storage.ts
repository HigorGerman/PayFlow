import { AuthLoginResponse, SavedAccount, UserResponse } from "./types";

const ACCOUNTS_KEY = "payflow.saved_accounts.v1";
const ACTIVE_ACCOUNT_ID_KEY = "payflow.active_account_id.v1";
const REAL_AUTH_SESSION_KEY = "payflow.real_auth_session.v1";

export function loadAuthSession(): AuthLoginResponse | null {
  if (typeof window === "undefined") return null;
  try {
    const raw = window.localStorage.getItem(REAL_AUTH_SESSION_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as AuthLoginResponse;
    return parsed?.accessToken && parsed?.user ? parsed : null;
  } catch {
    return null;
  }
}

export function saveAuthSession(session: AuthLoginResponse | null): void {
  if (typeof window === "undefined") return;
  if (session) {
    window.localStorage.setItem(REAL_AUTH_SESSION_KEY, JSON.stringify(session));
  } else {
    window.localStorage.removeItem(REAL_AUTH_SESSION_KEY);
  }
}

export function loadSavedAccounts(): SavedAccount[] {
  if (typeof window === "undefined") return [];
  try {
    const raw = window.localStorage.getItem(ACCOUNTS_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

export function saveAccounts(accounts: SavedAccount[]): void {
  if (typeof window === "undefined") return;
  window.localStorage.setItem(ACCOUNTS_KEY, JSON.stringify(accounts));
}

export function upsertSavedAccount(
  user: UserResponse,
  accessToken?: string
): SavedAccount[] {
  const current = loadSavedAccounts();
  const existing = current.find((acc) => acc.id === user.id);
  const entry: SavedAccount = {
    id: user.id,
    fullName: user.fullName,
    document: user.document,
    email: user.email,
    accountType: user.accountType,
    walletId: user.walletId,
    createdAt: user.createdAt,
    accessToken: accessToken ?? existing?.accessToken,
  };
  const filtered = current.filter((acc) => acc.id !== entry.id);
  const next = [entry, ...filtered];
  saveAccounts(next);
  return next;
}

export function removeSavedAccount(accountId: string): SavedAccount[] {
  const next = loadSavedAccounts().filter((acc) => acc.id !== accountId);
  saveAccounts(next);
  return next;
}

export function loadActiveAccountId(): string | null {
  if (typeof window === "undefined") return null;
  return window.localStorage.getItem(ACTIVE_ACCOUNT_ID_KEY);
}

export function saveActiveAccountId(accountId: string | null): void {
  if (typeof window === "undefined") return;
  if (accountId) {
    window.localStorage.setItem(ACTIVE_ACCOUNT_ID_KEY, accountId);
  } else {
    window.localStorage.removeItem(ACTIVE_ACCOUNT_ID_KEY);
  }
}
