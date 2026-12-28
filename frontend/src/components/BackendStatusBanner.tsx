"use client";

import { useEffect, useState } from "react";
import { AlertTriangle, CheckCircle2, RefreshCw, WifiOff } from "lucide-react";
import { BackendHealthState, checkBackendStatus } from "@/lib/api";

export function BackendStatusBanner() {
  const [state, setState] = useState<BackendHealthState>("checking");
  const [rechecking, setRechecking] = useState(false);

  async function verify() {
    setRechecking(true);
    const next = await checkBackendStatus();
    setState(next);
    setRechecking(false);
  }

  useEffect(() => {
    verify();
  }, []);

  if (state === "checking") {
    return (
      <div className="inline-flex items-center gap-2 rounded-full border border-line bg-surface px-3 py-1 text-xs text-muted">
        <span className="h-2 w-2 animate-pulse rounded-full bg-muted" />
        Verificando conexão com a API...
      </div>
    );
  }

  if (state === "online-v2") {
    return (
      <div className="inline-flex items-center gap-2 rounded-full border border-line bg-surface px-3 py-1 text-xs text-ink">
        <CheckCircle2 className="h-3.5 w-3.5 text-accent" strokeWidth={2} />
        <span>API PayFlow conectada · JWT, Chaves & Estorno ativos</span>
      </div>
    );
  }

  if (state === "outdated-v1") {
    return (
      <div className="w-full rounded-xl border border-accent/35 bg-accent-soft p-4 text-left text-xs text-ink">
        <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
          <div className="flex items-start gap-3">
            <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-accent" strokeWidth={1.75} />
            <div className="space-y-1">
              <p className="font-semibold text-ink">
                Reinicie o back-end para carregar as novas rotas (Login JWT, Chaves e Estorno)
              </p>
              <p className="leading-relaxed text-muted">
                Detectamos que a porta <code className="font-mono text-ink">8080</code> ainda
                está rodando a compilação anterior da API (por isso aparecia{" "}
                <strong>&ldquo;Rota não encontrada&rdquo;</strong> ao tentar fazer login). No
                terminal do back-end, pressione <code className="font-mono text-ink">Ctrl + C</code>{" "}
                e execute novamente:
              </p>
              <pre className="mt-1.5 inline-block rounded-md border border-line bg-surface px-2.5 py-1 font-mono text-[11px] text-ink">
                mvn spring-boot:run
              </pre>
            </div>
          </div>

          <button
            type="button"
            onClick={verify}
            disabled={rechecking}
            className="pf-btn-secondary shrink-0 px-3 py-1.5 text-xs"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${rechecking ? "animate-spin" : ""}`} />
            Verificar novamente
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="w-full rounded-xl border border-line bg-surface p-4 text-left text-xs text-ink">
      <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
        <div className="flex items-start gap-3">
          <WifiOff className="mt-0.5 h-4 w-4 shrink-0 text-accent" strokeWidth={1.75} />
          <div className="space-y-1">
            <p className="font-semibold text-ink">Back-end offline na porta 8080</p>
            <p className="text-muted">
              Inicie a API na raiz do projeto com{" "}
              <code className="rounded bg-canvas px-1.5 py-0.5 font-mono text-ink">
                mvn spring-boot:run
              </code>{" "}
              para operar.
            </p>
          </div>
        </div>

        <button
          type="button"
          onClick={verify}
          disabled={rechecking}
          className="pf-btn-secondary shrink-0 px-3 py-1.5 text-xs"
        >
          <RefreshCw className={`h-3.5 w-3.5 ${rechecking ? "animate-spin" : ""}`} />
          Tentar reconectar
        </button>
      </div>
    </div>
  );
}
