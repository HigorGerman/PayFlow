"use client";

import { AlertCircle, X } from "lucide-react";
import { ApiProblemError } from "@/lib/api";

interface ProblemAlertProps {
  error: ApiProblemError | null;
  onDismiss?: () => void;
}

export function ProblemAlert({ error, onDismiss }: ProblemAlertProps) {
  if (!error) return null;

  return (
    <div
      role="alert"
      className="rounded-xl border border-accent/25 bg-accent-soft p-4 text-sm text-ink"
    >
      <div className="flex items-start justify-between gap-3">
        <div className="flex items-start gap-3">
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-accent" strokeWidth={1.75} />
          <div className="space-y-1">
            <div className="flex flex-wrap items-center gap-2">
              <p className="font-medium text-ink">{error.title}</p>
              {error.status > 0 && (
                <span className="rounded border border-accent/25 bg-surface px-1.5 py-0.5 font-mono text-[11px] text-accent">
                  HTTP {error.status}
                </span>
              )}
              {error.errorCode && (
                <span className="font-mono text-[11px] text-muted">
                  {error.errorCode}
                </span>
              )}
              {error.retryAfterSeconds && (
                <span className="rounded border border-line bg-surface px-1.5 py-0.5 font-mono text-[10px] text-muted">
                  aguarde ~{error.retryAfterSeconds}s
                </span>
              )}
            </div>
            <p className="text-[13px] leading-relaxed text-muted">{error.detail}</p>
            {error.correlationId && (
              <p className="pt-0.5 font-mono text-[10px] text-muted">
                X-Correlation-Id: {error.correlationId}
              </p>
            )}
            {error.fieldErrors.length > 0 && (
              <ul className="mt-2 space-y-1 border-t border-accent/15 pt-2 text-xs text-ink">
                {error.fieldErrors.map((fe, idx) => (
                  <li key={`${fe.field}-${idx}`} className="flex items-center gap-1.5">
                    <span className="font-mono text-[11px] text-accent">{fe.field}:</span>
                    <span className="text-muted">{fe.message}</span>
                  </li>
                ))}
              </ul>
            )}
          </div>
        </div>
        {onDismiss && (
          <button
            type="button"
            onClick={onDismiss}
            aria-label="Fechar alerta"
            className="rounded-md p-1 text-muted transition-colors hover:bg-surface hover:text-ink"
          >
            <X className="h-4 w-4" strokeWidth={1.75} />
          </button>
        )}
      </div>
    </div>
  );
}
