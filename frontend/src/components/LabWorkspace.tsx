"use client";

import { FormEvent, useCallback, useEffect, useState } from "react";
import { ArrowLeftRight, FlaskConical, KeyRound, ListOrdered, Users, Wallet } from "lucide-react";
import { ApiProblemError, getWallet, loginUser } from "@/lib/api";
import { shortenUuid } from "@/lib/format";
import {
  loadActiveAccountId,
  loadSavedAccounts,
  removeSavedAccount,
  saveActiveAccountId,
  upsertSavedAccount,
} from "@/lib/storage";
import { SavedAccount, UserResponse, WalletResponse } from "@/lib/types";
import { AccountsSection } from "./AccountsSection";
import { ProblemAlert } from "./ProblemAlert";
import { StatementSection } from "./StatementSection";
import { WalletSection } from "./WalletSection";

type LabSubTab = "accounts" | "wallet" | "statement";

export function LabWorkspace() {
  const [accounts, setAccounts] = useState<SavedAccount[]>([]);
  const [activeAccountId, setActiveAccountId] = useState<string | null>(null);
  const [subTab, setSubTab] = useState<LabSubTab>("accounts");

  const [wallet, setWallet] = useState<WalletResponse | null>(null);
  const [loadingWallet, setLoadingWallet] = useState(false);
  const [refreshSignal, setRefreshSignal] = useState(0);

  const [reauthPassword, setReauthPassword] = useState("Senha@123");
  const [reauthing, setReauthing] = useState(false);
  const [reauthError, setReauthError] = useState<ApiProblemError | null>(null);

  useEffect(() => {
    const saved = loadSavedAccounts();
    const storedActiveId = loadActiveAccountId();
    setAccounts(saved);

    const validActive =
      saved.find((acc) => acc.id === storedActiveId)?.id ?? saved[0]?.id ?? null;

    setActiveAccountId(validActive);
    saveActiveAccountId(validActive);
    setSubTab(validActive ? "wallet" : "accounts");
  }, []);

  const activeAccount =
    accounts.find((acc) => acc.id === activeAccountId) ?? null;

  const refreshWallet = useCallback(async (): Promise<WalletResponse | null> => {
    if (!activeAccount || !activeAccount.accessToken) {
      setWallet(null);
      return null;
    }
    setLoadingWallet(true);
    try {
      const data = await getWallet(activeAccount.id, activeAccount.accessToken);
      setWallet(data);
      return data;
    } catch (err) {
      if (err instanceof ApiProblemError && err.status === 401) {
        // Clear expired/invalid token on saved account so user can reauthenticate cleanly
        const updated = accounts.map((a) =>
          a.id === activeAccount.id ? { ...a, accessToken: undefined } : a
        );
        setAccounts(updated);
      }
      setWallet(null);
      return null;
    } finally {
      setLoadingWallet(false);
    }
  }, [activeAccount, accounts]);

  useEffect(() => {
    if (activeAccount?.accessToken) {
      refreshWallet();
    } else {
      setWallet(null);
    }
  }, [activeAccount?.id, activeAccount?.accessToken, refreshWallet]);

  function handleAccountCreated(user: UserResponse, accessToken?: string) {
    const updated = upsertSavedAccount(user, accessToken);
    setAccounts(updated);
    setActiveAccountId(user.id);
    saveActiveAccountId(user.id);
    setWallet({
      walletId: user.walletId,
      userId: user.id,
      fullName: user.fullName,
      accountType: user.accountType,
      balance: user.balance,
      updatedAt: user.createdAt,
    });
    setSubTab("wallet");
  }

  function handleSelectAccount(accountId: string) {
    setActiveAccountId(accountId);
    saveActiveAccountId(accountId);
    setReauthError(null);
    setSubTab("wallet");
  }

  function handleRemoveAccount(accountId: string) {
    const next = removeSavedAccount(accountId);
    setAccounts(next);
    if (activeAccountId === accountId) {
      const fallback = next[0]?.id ?? null;
      setActiveAccountId(fallback);
      saveActiveAccountId(fallback);
      if (!fallback) {
        setWallet(null);
        setSubTab("accounts");
      }
    }
  }

  async function handleQuickReauth(e: FormEvent) {
    e.preventDefault();
    if (!activeAccount) return;
    setReauthError(null);
    setReauthing(true);
    try {
      const auth = await loginUser({
        email: activeAccount.email,
        password: reauthPassword,
      });
      const updated = upsertSavedAccount(auth.user, auth.accessToken);
      setAccounts(updated);
    } catch (err) {
      if (err instanceof ApiProblemError) {
        setReauthError(err);
      }
    } finally {
      setReauthing(false);
    }
  }

  return (
    <div className="space-y-6">
      {/* Cabeçalho do Modo Laboratório */}
      <div className="pf-card px-6 pt-5">
        <div className="flex flex-col justify-between gap-4 pb-4 sm:flex-row sm:items-center">
          <div className="flex items-start gap-3">
            <div className="mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-lg border border-accent/25 bg-accent-soft text-accent">
              <FlaskConical className="h-4 w-4" strokeWidth={1.75} />
            </div>
            <div>
              <h1 className="text-sm font-semibold text-ink">
                Modo Laboratório & Simulação Técnica
              </h1>
              <p className="text-xs text-muted">
                Ambiente para testar múltiplas contas, cabeçalho{" "}
                <code className="font-mono">Idempotency-Key</code>, duplo clique concorrente
                e respostas RFC 7807.
              </p>
            </div>
          </div>

          {accounts.length > 0 && (
            <div className="flex items-center gap-2">
              <ArrowLeftRight className="h-3.5 w-3.5 text-muted" strokeWidth={1.75} />
              <select
                aria-label="Alternar conta do laboratório"
                value={activeAccountId ?? ""}
                onChange={(e) => {
                  setActiveAccountId(e.target.value);
                  saveActiveAccountId(e.target.value);
                  setReauthError(null);
                }}
                className="rounded-lg border border-line bg-canvas px-3 py-1.5 text-xs font-medium text-ink focus:border-accent focus:outline-none"
              >
                {accounts.map((acc) => (
                  <option key={acc.id} value={acc.id}>
                    {acc.fullName} ({acc.accountType}) · {shortenUuid(acc.id)}
                  </option>
                ))}
              </select>
            </div>
          )}
        </div>

        {/* Sub-navegação original preservada */}
        <nav aria-label="Abas do laboratório" className="-mb-px flex gap-6 border-t border-line">
          <button
            type="button"
            onClick={() => setSubTab("accounts")}
            className={`inline-flex items-center gap-2 border-b-2 py-3 text-xs font-medium transition-colors ${
              subTab === "accounts"
                ? "border-accent text-accent"
                : "border-transparent text-muted hover:text-ink"
            }`}
          >
            <Users className="h-3.5 w-3.5" strokeWidth={1.75} />
            1. Contas & Cadastro
          </button>

          <button
            type="button"
            onClick={() => setSubTab("wallet")}
            className={`inline-flex items-center gap-2 border-b-2 py-3 text-xs font-medium transition-colors ${
              subTab === "wallet"
                ? "border-accent text-accent"
                : "border-transparent text-muted hover:text-ink"
            }`}
          >
            <Wallet className="h-3.5 w-3.5" strokeWidth={1.75} />
            2. Carteira & Idempotência
          </button>

          <button
            type="button"
            onClick={() => setSubTab("statement")}
            className={`inline-flex items-center gap-2 border-b-2 py-3 text-xs font-medium transition-colors ${
              subTab === "statement"
                ? "border-accent text-accent"
                : "border-transparent text-muted hover:text-ink"
            }`}
          >
            <ListOrdered className="h-3.5 w-3.5" strokeWidth={1.75} />
            3. Extrato Paginado
          </button>
        </nav>
      </div>

      {/* Conteúdo das sub-abas do Laboratório */}
      {subTab === "accounts" ? (
        <AccountsSection
          accounts={accounts}
          activeAccountId={activeAccountId}
          onAccountCreated={handleAccountCreated}
          onSelectAccount={handleSelectAccount}
          onRemoveAccount={handleRemoveAccount}
        />
      ) : !activeAccount ? (
        <div className="pf-card px-6 py-14 text-center">
          <p className="text-sm font-medium text-ink">
            Selecione ou crie uma conta de teste
          </p>
          <p className="mx-auto mt-1 max-w-md text-xs text-muted">
            Crie contas Demo em 1 clique na aba Contas & Cadastro para iniciar os testes.
          </p>
          <button
            type="button"
            onClick={() => setSubTab("accounts")}
            className="pf-btn-primary mt-5"
          >
            Ir para Contas & Cadastro
          </button>
        </div>
      ) : !activeAccount.accessToken ? (
        <div className="pf-card mx-auto max-w-lg space-y-4 p-6">
          <div>
            <h2 className="text-sm font-semibold text-ink">
              Autenticar JWT para {activeAccount.fullName}
            </h2>
            <p className="mt-1 text-xs text-muted">
              Esta conta foi salva antes da ativação do JWT. Informe a senha (padrão Demo:{" "}
              <code className="font-mono text-ink">Senha@123</code>) para vincular o token
              Bearer.
            </p>
          </div>
          <ProblemAlert error={reauthError} onDismiss={() => setReauthError(null)} />
          <form onSubmit={handleQuickReauth} className="flex gap-2">
            <input
              type="password"
              required
              value={reauthPassword}
              onChange={(e) => setReauthPassword(e.target.value)}
              placeholder="Senha da conta"
              className="pf-input text-xs"
            />
            <button type="submit" disabled={reauthing} className="pf-btn-primary shrink-0 text-xs">
              <KeyRound className="h-3.5 w-3.5" />
              {reauthing ? "Autenticando..." : "Obter JWT"}
            </button>
          </form>
        </div>
      ) : subTab === "wallet" ? (
        <WalletSection
          activeAccount={activeAccount}
          token={activeAccount.accessToken}
          allAccounts={accounts}
          wallet={wallet}
          loadingWallet={loadingWallet}
          onRefreshWallet={refreshWallet}
          onTransactionCompleted={() => setRefreshSignal((n) => n + 1)}
        />
      ) : (
        <StatementSection
          activeAccount={activeAccount}
          token={activeAccount.accessToken}
          refreshSignal={refreshSignal}
          onRefundCompleted={() => refreshWallet()}
        />
      )}
    </div>
  );
}
