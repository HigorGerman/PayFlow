"use client";

import { FormEvent, useState } from "react";
import Link from "next/link";
import { ArrowRight, Lock, UserPlus } from "lucide-react";
import { ApiProblemError, createUser, loginUser } from "@/lib/api";
import { AccountType, AuthLoginResponse } from "@/lib/types";
import { BackendStatusBanner } from "./BackendStatusBanner";
import { ProblemAlert } from "./ProblemAlert";

interface AuthScreenProps {
  initialMode?: "login" | "register";
  onAuthenticated: (session: AuthLoginResponse) => void;
}

export function AuthScreen({
  initialMode = "login",
  onAuthenticated,
}: AuthScreenProps) {
  const [mode, setMode] = useState<"login" | "register">(initialMode);
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");

  const [fullName, setFullName] = useState("");
  const [document, setDocument] = useState("");
  const [accountType, setAccountType] = useState<AccountType>("COMMON");

  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<ApiProblemError | null>(null);

  async function handleLogin(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      const session = await loginUser({
        email: email.trim(),
        password,
      });
      onAuthenticated(session);
    } catch (err) {
      if (err instanceof ApiProblemError) {
        setError(err);
      }
    } finally {
      setSubmitting(false);
    }
  }

  async function handleRegister(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      await createUser({
        fullName: fullName.trim(),
        document: document.trim(),
        email: email.trim(),
        password,
        accountType,
      });
      const session = await loginUser({
        email: email.trim(),
        password,
      });
      onAuthenticated(session);
    } catch (err) {
      if (err instanceof ApiProblemError) {
        setError(err);
      }
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="mx-auto max-w-md space-y-5 py-4 sm:py-6">
      <div className="flex justify-center">
        <BackendStatusBanner />
      </div>

      <div className="text-center">
        <div className="mx-auto mb-3 inline-flex h-10 w-10 items-center justify-center rounded-xl border border-accent/20 bg-accent-soft text-accent">
          <Lock className="h-4 w-4" strokeWidth={1.75} />
        </div>
        <h1 className="text-xl font-semibold tracking-tight text-ink">
          {mode === "login" ? "Acesse sua conta PayFlow" : "Abra sua conta digital"}
        </h1>
        <p className="mt-1 text-xs text-muted">
          Autenticação protegida por JWT e criptografia BCrypt.
        </p>
      </div>

      <div className="pf-card p-6 sm:p-7">
        {/* Seletor Login / Cadastro */}
        <div className="mb-6 grid grid-cols-2 rounded-lg border border-line bg-canvas p-1">
          <button
            type="button"
            onClick={() => {
              setMode("login");
              setError(null);
            }}
            className={`rounded-md py-2 text-xs font-medium transition-colors ${
              mode === "login"
                ? "bg-surface text-ink shadow-sm"
                : "text-muted hover:text-ink"
            }`}
          >
            Entrar
          </button>
          <button
            type="button"
            onClick={() => {
              setMode("register");
              setError(null);
            }}
            className={`rounded-md py-2 text-xs font-medium transition-colors ${
              mode === "register"
                ? "bg-surface text-ink shadow-sm"
                : "text-muted hover:text-ink"
            }`}
          >
            Criar conta
          </button>
        </div>

        <div className="mb-4">
          <ProblemAlert error={error} onDismiss={() => setError(null)} />
        </div>

        {mode === "login" ? (
          <form onSubmit={handleLogin} className="space-y-4">
            <div>
              <label htmlFor="auth-login-email" className="pf-label">
                E-mail
              </label>
              <input
                id="auth-login-email"
                type="email"
                required
                autoComplete="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="voce@exemplo.com"
                className="pf-input"
              />
            </div>

            <div>
              <label htmlFor="auth-login-password" className="pf-label">
                Senha
              </label>
              <input
                id="auth-login-password"
                type="password"
                required
                autoComplete="current-password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="••••••••"
                className="pf-input"
              />
            </div>

            <button type="submit" disabled={submitting} className="pf-btn-primary w-full">
              {submitting ? "Autenticando..." : "Entrar na conta"}
              <ArrowRight className="h-4 w-4" strokeWidth={2} />
            </button>
          </form>
        ) : (
          <form onSubmit={handleRegister} className="space-y-4">
            <div>
              <span className="pf-label">Perfil da conta</span>
              <div className="grid grid-cols-2 gap-2">
                <button
                  type="button"
                  onClick={() => setAccountType("COMMON")}
                  className={`rounded-lg border px-3 py-2.5 text-left transition-colors ${
                    accountType === "COMMON"
                      ? "border-accent bg-accent-soft text-ink"
                      : "border-line bg-surface text-muted hover:bg-canvas"
                  }`}
                >
                  <div className="text-xs font-semibold text-ink">Pessoa / Comum</div>
                  <div className="mt-0.5 text-[11px] text-muted">Envia e recebe</div>
                </button>
                <button
                  type="button"
                  onClick={() => setAccountType("MERCHANT")}
                  className={`rounded-lg border px-3 py-2.5 text-left transition-colors ${
                    accountType === "MERCHANT"
                      ? "border-accent bg-accent-soft text-ink"
                      : "border-line bg-surface text-muted hover:bg-canvas"
                  }`}
                >
                  <div className="text-xs font-semibold text-ink">Lojista</div>
                  <div className="mt-0.5 text-[11px] text-muted">Recebe vendas</div>
                </button>
              </div>
            </div>

            <div>
              <label htmlFor="auth-reg-name" className="pf-label">
                {accountType === "MERCHANT" ? "Razão social ou nome da loja" : "Nome completo"}
              </label>
              <input
                id="auth-reg-name"
                type="text"
                required
                value={fullName}
                onChange={(e) => setFullName(e.target.value)}
                placeholder={
                  accountType === "MERCHANT"
                    ? "Ex: Cafeteria Horizonte LTDA"
                    : "Ex: Marina Alves"
                }
                className="pf-input"
              />
            </div>

            <div>
              <label htmlFor="auth-reg-doc" className="pf-label">
                CPF (11 dígitos) ou CNPJ (14 dígitos)
              </label>
              <input
                id="auth-reg-doc"
                type="text"
                required
                value={document}
                onChange={(e) => setDocument(e.target.value)}
                placeholder="Somente números ou formatado"
                className="pf-input font-mono text-xs"
              />
            </div>

            <div>
              <label htmlFor="auth-reg-email" className="pf-label">
                E-mail (também será sua chave de recebimento)
              </label>
              <input
                id="auth-reg-email"
                type="email"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="nome@dominio.com"
                className="pf-input"
              />
            </div>

            <div>
              <label htmlFor="auth-reg-password" className="pf-label">
                Criar senha (mínimo 6 caracteres)
              </label>
              <input
                id="auth-reg-password"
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
              <UserPlus className="h-4 w-4" strokeWidth={2} />
              {submitting ? "Abrindo conta..." : "Criar conta e entrar"}
            </button>
          </form>
        )}
      </div>

      <p className="text-center text-xs text-muted">
        Deseja testar idempotência, duplo clique e alternância rápida de contas?{" "}
        <Link
          href="/laboratorio"
          className="font-medium text-accent underline-offset-4 hover:underline"
        >
          Abrir Modo Laboratório
        </Link>
      </p>
    </div>
  );
}
