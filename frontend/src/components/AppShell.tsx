"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { FlaskConical, Home, Landmark, LogIn, LogOut } from "lucide-react";
import { API_BASE_URL } from "@/lib/api";
import { loadAuthSession, saveAuthSession } from "@/lib/storage";
import { AuthLoginResponse } from "@/lib/types";
import { AccountBadge } from "./AccountBadge";

interface AppShellProps {
  children: React.ReactNode;
}

export function AppShell({ children }: AppShellProps) {
  const pathname = usePathname();
  const router = useRouter();
  const [session, setSession] = useState<AuthLoginResponse | null>(null);

  useEffect(() => {
    setSession(loadAuthSession());
  }, [pathname]);

  function handleLogout() {
    saveAuthSession(null);
    setSession(null);
    router.push("/");
  }

  const isHome = pathname === "/";
  const isAccountArea =
    pathname.startsWith("/conta") ||
    pathname.startsWith("/login") ||
    pathname.startsWith("/cadastro");
  const isLab = pathname.startsWith("/laboratorio");

  return (
    <div className="flex min-h-screen flex-col bg-canvas text-ink">
      <header className="border-b border-line bg-surface">
        <div className="mx-auto flex max-w-5xl flex-col justify-between gap-3 px-6 py-4 sm:flex-row sm:items-center">
          <div className="flex flex-wrap items-center justify-between gap-4">
            <Link
              href="/"
              className="flex items-center gap-2.5 transition-opacity hover:opacity-80"
            >
              <span
                aria-hidden="true"
                className="inline-block h-2.5 w-2.5 rounded-full bg-accent"
              />
              <span className="text-base font-semibold tracking-tight text-ink">
                PayFlow
              </span>
            </Link>

            <nav
              aria-label="Navegação principal"
              className="inline-flex items-center rounded-lg border border-line bg-canvas p-1"
            >
              <Link
                href="/"
                className={`inline-flex items-center gap-1.5 rounded-md px-3 py-1.5 text-xs font-medium transition-colors ${
                  isHome
                    ? "bg-surface text-ink shadow-sm"
                    : "text-muted hover:text-ink"
                }`}
              >
                <Home
                  className={`h-3.5 w-3.5 ${isHome ? "text-accent" : "text-muted"}`}
                  strokeWidth={1.75}
                />
                Início
              </Link>

              <Link
                href={session ? "/conta" : "/login"}
                className={`inline-flex items-center gap-1.5 rounded-md px-3 py-1.5 text-xs font-medium transition-colors ${
                  isAccountArea
                    ? "bg-surface text-ink shadow-sm"
                    : "text-muted hover:text-ink"
                }`}
              >
                <Landmark
                  className={`h-3.5 w-3.5 ${
                    isAccountArea ? "text-accent" : "text-muted"
                  }`}
                  strokeWidth={1.75}
                />
                Conta Digital
              </Link>

              <Link
                href="/laboratorio"
                className={`inline-flex items-center gap-1.5 rounded-md px-3 py-1.5 text-xs font-medium transition-colors ${
                  isLab
                    ? "bg-surface text-ink shadow-sm"
                    : "text-muted hover:text-ink"
                }`}
              >
                <FlaskConical
                  className={`h-3.5 w-3.5 ${isLab ? "text-accent" : "text-muted"}`}
                  strokeWidth={1.75}
                />
                Laboratório
              </Link>
            </nav>
          </div>

          <div className="flex items-center justify-end gap-2.5">
            {session ? (
              <>
                <Link
                  href="/conta"
                  className="flex items-center gap-2 rounded-lg px-2 py-1 transition-colors hover:bg-canvas"
                >
                  <span className="text-xs font-medium text-ink">
                    {session.user.fullName}
                  </span>
                  <AccountBadge type={session.user.accountType} />
                </Link>
                <button
                  type="button"
                  onClick={handleLogout}
                  className="inline-flex items-center gap-1.5 rounded-lg border border-line bg-surface px-2.5 py-1.5 text-xs font-medium text-muted transition-colors hover:border-accent/40 hover:text-accent"
                >
                  <LogOut className="h-3.5 w-3.5" strokeWidth={1.75} />
                  Sair
                </button>
              </>
            ) : (
              <div className="flex items-center gap-2">
                <Link href="/login" className="pf-btn-secondary px-3 py-1.5 text-xs">
                  <LogIn className="h-3.5 w-3.5" strokeWidth={1.75} />
                  Entrar
                </Link>
                <Link href="/cadastro" className="pf-btn-primary px-3 py-1.5 text-xs">
                  Criar conta
                </Link>
              </div>
            )}
          </div>
        </div>
      </header>

      <main className="mx-auto w-full max-w-5xl flex-1 px-6 py-8 sm:py-10">
        {children}
      </main>

      <footer className="mx-auto w-full max-w-5xl px-6 pb-10 pt-4 text-xs text-muted">
        <div className="flex flex-col justify-between gap-2 border-t border-line pt-5 sm:flex-row sm:items-center">
          <span>
            PayFlow · Autenticação JWT, transferências por chave, estornos atômicos e idempotência
          </span>
          <span className="font-mono text-[11px]">API: {API_BASE_URL}</span>
        </div>
      </footer>
    </div>
  );
}
