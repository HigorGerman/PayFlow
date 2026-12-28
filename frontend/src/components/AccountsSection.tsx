"use client";

import { FormEvent, useState } from "react";
import { Check, Copy, KeyRound, Plus, Sparkles, Trash2, UserCheck } from "lucide-react";
import { ApiProblemError, createUser, loginUser } from "@/lib/api";
import { formatDocument, parseCurrencyInput } from "@/lib/format";
import { AccountType, SavedAccount, UserResponse } from "@/lib/types";
import { AccountBadge } from "./AccountBadge";
import { ProblemAlert } from "./ProblemAlert";

interface AccountsSectionProps {
  accounts: SavedAccount[];
  activeAccountId: string | null;
  onAccountCreated: (user: UserResponse, accessToken?: string) => void;
  onSelectAccount: (accountId: string) => void;
  onRemoveAccount: (accountId: string) => void;
}

export function AccountsSection({
  accounts,
  activeAccountId,
  onAccountCreated,
  onSelectAccount,
  onRemoveAccount,
}: AccountsSectionProps) {
  const [accountType, setAccountType] = useState<AccountType>("COMMON");
  const [fullName, setFullName] = useState("");
  const [document, setDocument] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [initialBalance, setInitialBalance] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<ApiProblemError | null>(null);
  const [copiedId, setCopiedId] = useState<string | null>(null);

  const [loginImportEmail, setLoginImportEmail] = useState("");
  const [loginImportPassword, setLoginImportPassword] = useState("");
  const [importing, setImporting] = useState(false);

  function fillQuickExample(targetType: AccountType) {
    const suffix = Math.floor(1000 + Math.random() * 9000);
    setAccountType(targetType);
    if (targetType === "COMMON") {
      const randomCpf = `${Math.floor(10000000000 + Math.random() * 89999999999)}`;
      setFullName(`Helena Costa ${suffix}`);
      setDocument(randomCpf);
      setEmail(`helena.${suffix}@payflow.dev`);
      setPassword("Senha@123");
      setInitialBalance("250,00");
    } else {
      const randomCnpj = `${Math.floor(10000000 + Math.random() * 89999999)}0001${Math.floor(
        10 + Math.random() * 89
      )}`;
      setFullName(`Atelier Café ${suffix} LTDA`);
      setDocument(randomCnpj);
      setEmail(`financeiro.${suffix}@ateliercafe.dev`);
      setPassword("Senha@123");
      setInitialBalance("0,00");
    }
    setError(null);
  }

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setSubmitting(true);

    try {
      const parsedInitial = initialBalance.trim()
        ? parseCurrencyInput(initialBalance)
        : undefined;

      const created = await createUser({
        fullName: fullName.trim(),
        document: document.trim(),
        email: email.trim(),
        password,
        accountType,
        initialBalance:
          parsedInitial !== null && parsedInitial !== undefined ? parsedInitial : undefined,
      });

      const loginRes = await loginUser({
        email: email.trim(),
        password,
      });

      setFullName("");
      setDocument("");
      setEmail("");
      setPassword("");
      setInitialBalance("");
      onAccountCreated(created, loginRes.accessToken);
    } catch (err) {
      if (err instanceof ApiProblemError) {
        setError(err);
      }
    } finally {
      setSubmitting(false);
    }
  }

  async function handleLoginExistingToLab(e: FormEvent) {
    e.preventDefault();
    if (!loginImportEmail.trim() || !loginImportPassword) return;
    setError(null);
    setImporting(true);
    try {
      const auth = await loginUser({
        email: loginImportEmail.trim(),
        password: loginImportPassword,
      });
      onAccountCreated(auth.user, auth.accessToken);
      setLoginImportEmail("");
      setLoginImportPassword("");
    } catch (err) {
      if (err instanceof ApiProblemError) {
        setError(err);
      }
    } finally {
      setImporting(false);
    }
  }

  async function copyToClipboard(id: string) {
    try {
      await navigator.clipboard.writeText(id);
      setCopiedId(id);
      setTimeout(() => setCopiedId((prev) => (prev === id ? null : prev)), 1800);
    } catch {
      // ignore clipboard errors
    }
  }

  return (
    <div className="space-y-6">
      <ProblemAlert error={error} onDismiss={() => setError(null)} />

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        {/* Formulário de Cadastro */}
        <section className="pf-card p-6 lg:col-span-5">
          <div className="mb-5 flex items-start justify-between gap-2">
            <div>
              <h2 className="text-base font-semibold text-ink">Nova conta de teste</h2>
              <p className="mt-0.5 text-xs text-muted">
                Cria usuário, carteira e já autentica o token JWT no Laboratório.
              </p>
            </div>
            <div className="flex items-center gap-1.5">
              <button
                type="button"
                onClick={() => fillQuickExample("COMMON")}
                className="inline-flex items-center gap-1 rounded-md border border-line px-2 py-1 text-[11px] font-medium text-muted transition-colors hover:border-accent/40 hover:bg-accent-soft hover:text-accent"
                title="Preencher dados fictícios de Usuário Comum"
              >
                <Sparkles className="h-3 w-3" strokeWidth={1.75} />
                Demo Comum
              </button>
              <button
                type="button"
                onClick={() => fillQuickExample("MERCHANT")}
                className="inline-flex items-center gap-1 rounded-md border border-line px-2 py-1 text-[11px] font-medium text-muted transition-colors hover:border-accent/40 hover:bg-accent-soft hover:text-accent"
                title="Preencher dados fictícios de Lojista"
              >
                <Sparkles className="h-3 w-3" strokeWidth={1.75} />
                Demo Lojista
              </button>
            </div>
          </div>

          <form onSubmit={handleSubmit} className="space-y-4">
            <div>
              <span className="pf-label">Tipo de conta</span>
              <div className="grid grid-cols-2 gap-2">
                <button
                  type="button"
                  onClick={() => setAccountType("COMMON")}
                  className={`rounded-lg border px-3 py-2.5 text-left transition-colors ${
                    accountType === "COMMON"
                      ? "border-accent bg-accent-soft text-ink"
                      : "border-line bg-surface text-muted hover:bg-[#FAFAFA]"
                  }`}
                >
                  <div className="text-xs font-semibold text-ink">COMMON</div>
                  <div className="mt-0.5 text-[11px] text-muted">Envia e recebe</div>
                </button>
                <button
                  type="button"
                  onClick={() => setAccountType("MERCHANT")}
                  className={`rounded-lg border px-3 py-2.5 text-left transition-colors ${
                    accountType === "MERCHANT"
                      ? "border-accent bg-accent-soft text-ink"
                      : "border-line bg-surface text-muted hover:bg-[#FAFAFA]"
                  }`}
                >
                  <div className="text-xs font-semibold text-ink">MERCHANT</div>
                  <div className="mt-0.5 text-[11px] text-muted">Apenas recebe</div>
                </button>
              </div>
            </div>

            <div>
              <label htmlFor="pf-fullname" className="pf-label">
                Nome completo ou razão social
              </label>
              <input
                id="pf-fullname"
                type="text"
                required
                value={fullName}
                onChange={(e) => setFullName(e.target.value)}
                placeholder="Ex: Ana Beatriz Silva"
                className="pf-input"
              />
            </div>

            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <div>
                <label htmlFor="pf-document" className="pf-label">
                  CPF ou CNPJ
                </label>
                <input
                  id="pf-document"
                  type="text"
                  required
                  value={document}
                  onChange={(e) => setDocument(e.target.value)}
                  placeholder="11 ou 14 dígitos"
                  className="pf-input font-mono text-xs"
                />
              </div>
              <div>
                <label htmlFor="pf-initial-balance" className="pf-label">
                  Saldo inicial (opcional dev)
                </label>
                <input
                  id="pf-initial-balance"
                  type="text"
                  inputMode="decimal"
                  value={initialBalance}
                  onChange={(e) => setInitialBalance(e.target.value)}
                  placeholder="0,00"
                  className="pf-input tabular-nums"
                />
              </div>
            </div>

            <div>
              <label htmlFor="pf-email" className="pf-label">
                E-mail
              </label>
              <input
                id="pf-email"
                type="email"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="nome@dominio.com"
                className="pf-input"
              />
            </div>

            <div>
              <label htmlFor="pf-password" className="pf-label">
                Senha (mínimo 6 caracteres)
              </label>
              <input
                id="pf-password"
                type="password"
                required
                minLength={6}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="••••••••"
                className="pf-input"
              />
            </div>

            <button type="submit" disabled={submitting} className="pf-btn-primary w-full">
              <Plus className="h-4 w-4" strokeWidth={2} />
              {submitting ? "Criando e autenticando..." : "Criar conta no Laboratório"}
            </button>
          </form>
        </section>

        {/* Seleção de Contas Salvas */}
        <section className="pf-card flex flex-col justify-between p-6 lg:col-span-7">
          <div>
            <div className="mb-5 flex items-center justify-between">
              <div>
                <h2 className="text-base font-semibold text-ink">Contas do Laboratório</h2>
                <p className="mt-0.5 text-xs text-muted">
                  Salvas localmente com seus tokens JWT para alternar em 1 clique.
                </p>
              </div>
              <span className="rounded-full border border-line bg-canvas px-2.5 py-0.5 text-xs font-medium text-muted">
                {accounts.length} {accounts.length === 1 ? "conta" : "contas"}
              </span>
            </div>

            {accounts.length === 0 ? (
              <div className="rounded-xl border border-dashed border-line bg-canvas px-6 py-12 text-center">
                <p className="text-sm font-medium text-ink">Nenhuma conta no Laboratório</p>
                <p className="mx-auto mt-1 max-w-sm text-xs leading-relaxed text-muted">
                  Cadastre um usuário <strong>COMMON</strong> e um <strong>MERCHANT</strong> ao
                  lado (use os botões <em>Demo</em> para preencher em 1 clique) para simular
                  concorrência e idempotência.
                </p>
              </div>
            ) : (
              <div className="space-y-3">
                {accounts.map((acc) => {
                  const isActive = acc.id === activeAccountId;
                  const isCopied = copiedId === acc.id;
                  const hasJwt = Boolean(acc.accessToken);
                  return (
                    <div
                      key={acc.id}
                      className={`rounded-xl border p-4 transition-colors ${
                        isActive
                          ? "border-accent/40 bg-accent-soft/60"
                          : "border-line bg-surface hover:border-[#D4D4D4]"
                      }`}
                    >
                      <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
                        <div className="min-w-0 space-y-1">
                          <div className="flex flex-wrap items-center gap-2">
                            <span className="truncate text-sm font-semibold text-ink">
                              {acc.fullName}
                            </span>
                            <AccountBadge type={acc.accountType} highlighted={isActive} />
                            {isActive && (
                              <span className="rounded bg-accent px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-white">
                                Ativa
                              </span>
                            )}
                            {!hasJwt && (
                              <span className="rounded border border-accent/30 bg-surface px-1.5 py-0.5 text-[10px] font-medium text-accent">
                                Requer login JWT
                              </span>
                            )}
                          </div>
                          <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-muted">
                            <span>{formatDocument(acc.document)}</span>
                            {acc.email !== "—" && <span>· {acc.email}</span>}
                          </div>
                          <div className="flex items-center gap-2 pt-0.5">
                            <code className="rounded bg-canvas px-1.5 py-0.5 font-mono text-[11px] text-muted">
                              {acc.id}
                            </code>
                            <button
                              type="button"
                              onClick={() => copyToClipboard(acc.id)}
                              className="inline-flex items-center gap-1 text-[11px] font-medium text-muted transition-colors hover:text-accent"
                            >
                              {isCopied ? (
                                <>
                                  <Check className="h-3 w-3 text-accent" />
                                  <span className="text-accent">Copiado</span>
                                </>
                              ) : (
                                <>
                                  <Copy className="h-3 w-3" />
                                  <span>Copiar ID</span>
                                </>
                              )}
                            </button>
                          </div>
                        </div>

                        <div className="flex shrink-0 items-center gap-2">
                          <button
                            type="button"
                            onClick={() => onSelectAccount(acc.id)}
                            className={
                              isActive
                                ? "pf-btn-accent-soft px-3 py-1.5 text-xs"
                                : "pf-btn-secondary px-3 py-1.5 text-xs"
                            }
                          >
                            <UserCheck className="h-3.5 w-3.5" strokeWidth={1.75} />
                            {isActive ? "Simular carteira" : "Selecionar"}
                          </button>
                          <button
                            type="button"
                            onClick={() => onRemoveAccount(acc.id)}
                            title="Remover da lista local"
                            aria-label="Remover da lista local"
                            className="rounded-lg border border-transparent p-2 text-muted transition-colors hover:border-line hover:bg-canvas hover:text-ink"
                          >
                            <Trash2 className="h-3.5 w-3.5" strokeWidth={1.75} />
                          </button>
                        </div>
                      </div>
                    </div>
                  );
                })}
              </div>
            )}
          </div>

          {/* Adicionar/Autenticar conta existente via Login JWT */}
          <form
            onSubmit={handleLoginExistingToLab}
            className="mt-6 border-t border-line pt-4"
          >
            <label htmlFor="pf-lab-login-email" className="pf-label">
              Autenticar conta existente no Laboratório (obtém token JWT):
            </label>
            <div className="grid grid-cols-1 gap-2 sm:grid-cols-12">
              <input
                id="pf-lab-login-email"
                type="email"
                value={loginImportEmail}
                onChange={(e) => setLoginImportEmail(e.target.value)}
                placeholder="E-mail da conta"
                className="pf-input text-xs sm:col-span-5"
              />
              <input
                type="password"
                value={loginImportPassword}
                onChange={(e) => setLoginImportPassword(e.target.value)}
                placeholder="Senha"
                className="pf-input text-xs sm:col-span-4"
              />
              <button
                type="submit"
                disabled={importing || !loginImportEmail.trim() || !loginImportPassword}
                className="pf-btn-secondary px-3 py-2 text-xs sm:col-span-3"
              >
                <KeyRound className="h-3.5 w-3.5" strokeWidth={1.75} />
                {importing ? "Entrando..." : "Conectar"}
              </button>
            </div>
          </form>
        </section>
      </div>
    </div>
  );
}
