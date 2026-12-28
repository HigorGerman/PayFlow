"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import {
  ArrowRight,
  FlaskConical,
  KeyRound,
  RotateCcw,
  ShieldCheck,
  Wallet,
} from "lucide-react";
import { BackendStatusBanner } from "@/components/BackendStatusBanner";
import { formatBRL } from "@/lib/format";
import { loadAuthSession } from "@/lib/storage";
import { AuthLoginResponse } from "@/lib/types";

export default function LandingHomePage() {
  const [session, setSession] = useState<AuthLoginResponse | null>(null);

  useEffect(() => {
    setSession(loadAuthSession());
  }, []);

  return (
    <div className="space-y-10 py-4 sm:py-8">
      {/* Hero Minimalista */}
      <section className="pf-card p-8 sm:p-11">
        <div className="max-w-2xl space-y-5">
          <BackendStatusBanner />

          <h1 className="text-3xl font-semibold tracking-tight text-ink sm:text-4xl">
            Carteira digital com transferências por chave e liquidação atômica.
          </h1>

          <p className="text-sm leading-relaxed text-muted sm:text-base">
            Envie e receba pagamentos por <strong>e-mail, CPF ou CNPJ</strong> com
            confirmação prévia do destinatário, estorno auditável em um clique e proteção
            nativa contra concorrência e duplicidade.
          </p>

          {session ? (
            <div className="space-y-3 pt-2">
              <div className="inline-flex items-center gap-2 rounded-lg border border-line bg-canvas px-3.5 py-2 text-xs text-muted">
                <span>Sessão ativa como</span>
                <strong className="font-semibold text-ink">
                  {session.user.fullName}
                </strong>
                <span>·</span>
                <span className="font-mono text-ink">
                  {formatBRL(session.user.balance)}
                </span>
              </div>

              <div className="flex flex-wrap items-center gap-3">
                <Link href="/conta" className="pf-btn-primary px-5 py-3">
                  <Wallet className="h-4 w-4" strokeWidth={2} />
                  Acessar minha Conta Digital
                  <ArrowRight className="h-4 w-4" strokeWidth={2} />
                </Link>
                <Link href="/laboratorio" className="pf-btn-secondary px-5 py-3">
                  <FlaskConical className="h-4 w-4 text-accent" strokeWidth={1.75} />
                  Abrir Modo Laboratório
                </Link>
              </div>
            </div>
          ) : (
            <div className="flex flex-wrap items-center gap-3 pt-2">
              <Link href="/login" className="pf-btn-primary px-5 py-3">
                Entrar na minha conta
                <ArrowRight className="h-4 w-4" strokeWidth={2} />
              </Link>
              <Link href="/cadastro" className="pf-btn-secondary px-5 py-3">
                Abrir conta gratuita
              </Link>
              <Link href="/laboratorio" className="pf-btn-accent-soft px-4 py-3">
                <FlaskConical className="h-4 w-4" strokeWidth={1.75} />
                Modo Laboratório
              </Link>
            </div>
          )}
        </div>
      </section>

      {/* Cards das 3 Áreas Principais */}
      <section className="grid grid-cols-1 gap-5 md:grid-cols-3">
        <Link
          href={session ? "/conta" : "/login"}
          className="pf-card group flex flex-col justify-between p-6 transition-colors hover:border-accent/40"
        >
          <div className="space-y-3">
            <div className="inline-flex h-9 w-9 items-center justify-center rounded-lg border border-accent/20 bg-accent-soft text-accent">
              <KeyRound className="h-4 w-4" strokeWidth={1.75} />
            </div>
            <h2 className="text-base font-semibold text-ink">
              Transferência por Chave
            </h2>
            <p className="text-xs leading-relaxed text-muted">
              Digite o e-mail, CPF ou CNPJ, confira o nome e documento mascarado do
              recebedor antes de confirmar, com remetente validado via token JWT.
            </p>
          </div>
          <span className="mt-5 inline-flex items-center gap-1 text-xs font-medium text-accent">
            Acessar Conta Digital
            <ArrowRight className="h-3.5 w-3.5 transition-transform group-hover:translate-x-0.5" />
          </span>
        </Link>

        <Link
          href={session ? "/conta" : "/login"}
          className="pf-card group flex flex-col justify-between p-6 transition-colors hover:border-accent/40"
        >
          <div className="space-y-3">
            <div className="inline-flex h-9 w-9 items-center justify-center rounded-lg border border-accent/20 bg-accent-soft text-accent">
              <RotateCcw className="h-4 w-4" strokeWidth={1.75} />
            </div>
            <h2 className="text-base font-semibold text-ink">
              Estorno & Histórico Íntegro
            </h2>
            <p className="text-xs leading-relaxed text-muted">
              Devolva pagamentos recebidos diretamente pelo extrato. Gera registro reverso
              auditável com lock pessimista sem apagar a transação original.
            </p>
          </div>
          <span className="mt-5 inline-flex items-center gap-1 text-xs font-medium text-accent">
            Ver extrato e estornos
            <ArrowRight className="h-3.5 w-3.5 transition-transform group-hover:translate-x-0.5" />
          </span>
        </Link>

        <Link
          href="/laboratorio"
          className="pf-card group flex flex-col justify-between p-6 transition-colors hover:border-accent/40"
        >
          <div className="space-y-3">
            <div className="inline-flex h-9 w-9 items-center justify-center rounded-lg border border-accent/20 bg-accent-soft text-accent">
              <ShieldCheck className="h-4 w-4" strokeWidth={1.75} />
            </div>
            <h2 className="text-base font-semibold text-ink">
              Laboratório de Idempotência
            </h2>
            <p className="text-xs leading-relaxed text-muted">
              Crie contas Demo em 1 clique, alterne carteiras, inspecione o header{" "}
              <code className="font-mono">Idempotency-Key</code> e simule duplo clique
              concorrente.
            </p>
          </div>
          <span className="mt-5 inline-flex items-center gap-1 text-xs font-medium text-accent">
            Ir para o Laboratório
            <ArrowRight className="h-3.5 w-3.5 transition-transform group-hover:translate-x-0.5" />
          </span>
        </Link>
      </section>
    </div>
  );
}
