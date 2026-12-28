"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { Lock } from "lucide-react";
import { RealFintechApp } from "@/components/RealFintechApp";
import { loadAuthSession, saveAuthSession } from "@/lib/storage";
import { AuthLoginResponse } from "@/lib/types";

export default function AccountDashboardPage() {
  const router = useRouter();
  const [hydrated, setHydrated] = useState(false);
  const [session, setSession] = useState<AuthLoginResponse | null>(null);

  useEffect(() => {
    setSession(loadAuthSession());
    setHydrated(true);
  }, []);

  function handleUnauthorized() {
    saveAuthSession(null);
    setSession(null);
    router.push("/login");
  }

  if (!hydrated) {
    return (
      <div className="py-16 text-center text-xs text-muted">
        Carregando sua conta digital...
      </div>
    );
  }

  if (!session) {
    return (
      <div className="pf-card mx-auto max-w-md px-6 py-12 text-center">
        <div className="mx-auto mb-3 inline-flex h-10 w-10 items-center justify-center rounded-xl border border-accent/20 bg-accent-soft text-accent">
          <Lock className="h-4 w-4" strokeWidth={1.75} />
        </div>
        <h1 className="text-base font-semibold text-ink">Sessão não iniciada</h1>
        <p className="mt-1 text-xs leading-relaxed text-muted">
          Entre com seu e-mail e senha ou crie uma conta para acessar sua carteira
          digital.
        </p>
        <div className="mt-6 flex justify-center gap-3">
          <Link href="/login" className="pf-btn-primary">
            Entrar na conta
          </Link>
          <Link href="/cadastro" className="pf-btn-secondary">
            Criar conta
          </Link>
        </div>
      </div>
    );
  }

  return <RealFintechApp session={session} onUnauthorized={handleUnauthorized} />;
}
