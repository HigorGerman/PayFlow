"use client";

import { useCallback, useEffect, useState } from "react";
import {
  ArrowDownLeft,
  ArrowUpRight,
  ChevronLeft,
  ChevronRight,
  PlusCircle,
  RefreshCw,
  RotateCcw,
} from "lucide-react";
import { ApiProblemError, listLedger, refundTransfer } from "@/lib/api";
import { formatBRL, formatDateTime, shortenUuid } from "@/lib/format";
import { LedgerEntryItem, PageResponse, SavedAccount } from "@/lib/types";
import { ProblemAlert } from "./ProblemAlert";

interface StatementSectionProps {
  activeAccount: SavedAccount;
  token: string;
  refreshSignal: number;
  onRefundCompleted?: () => void;
}

export function StatementSection({
  activeAccount,
  token,
  refreshSignal,
  onRefundCompleted,
}: StatementSectionProps) {
  const [pageIndex, setPageIndex] = useState(0);
  const [pageSize, setPageSize] = useState(6);
  const [statement, setStatement] =
    useState<PageResponse<LedgerEntryItem> | null>(null);
  const [loading, setLoading] = useState(false);
  const [refundingId, setRefundingId] = useState<string | null>(null);
  const [error, setError] = useState<ApiProblemError | null>(null);

  useEffect(() => {
    setPageIndex(0);
  }, [activeAccount.id]);

  const fetchPage = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await listLedger(activeAccount.id, token, pageIndex, pageSize);
      setStatement(data);
    } catch (err) {
      if (err instanceof ApiProblemError) {
        setError(err);
      }
    } finally {
      setLoading(false);
    }
  }, [activeAccount.id, token, pageIndex, pageSize]);

  useEffect(() => {
    fetchPage();
  }, [fetchPage, refreshSignal]);

  async function handleRefund(transferId: string) {
    setError(null);
    setRefundingId(transferId);
    try {
      await refundTransfer(transferId, token);
      await fetchPage();
      onRefundCompleted?.();
    } catch (err) {
      if (err instanceof ApiProblemError) {
        setError(err);
      }
    } finally {
      setRefundingId(null);
    }
  }

  const items = statement?.content ?? [];

  return (
    <div className="space-y-4">
      <ProblemAlert error={error} onDismiss={() => setError(null)} />

      <section className="pf-card overflow-hidden">
        <div className="flex flex-col justify-between gap-3 border-b border-line p-6 sm:flex-row sm:items-center">
          <div>
            <h2 className="text-base font-semibold text-ink">
              Extrato Contábil (Ledger de Partidas Dobradas)
            </h2>
            <p className="mt-0.5 text-xs text-muted">
              Histórico imutável de depósitos, transferências e estornos de{" "}
              <strong className="font-medium text-ink">{activeAccount.fullName}</strong>.
            </p>
          </div>

          <div className="flex items-center gap-2">
            <select
              aria-label="Itens por página"
              value={pageSize}
              onChange={(e) => {
                setPageSize(Number(e.target.value));
                setPageIndex(0);
              }}
              className="rounded-lg border border-line bg-surface px-2.5 py-1.5 text-xs text-muted focus:border-accent focus:outline-none"
            >
              <option value={6}>6 por página</option>
              <option value={12}>12 por página</option>
              <option value={20}>20 por página</option>
            </select>

            <button
              type="button"
              onClick={fetchPage}
              disabled={loading}
              className="pf-btn-secondary px-3 py-1.5 text-xs"
            >
              <RefreshCw
                className={`h-3.5 w-3.5 ${loading ? "animate-spin text-accent" : ""}`}
                strokeWidth={1.75}
              />
              Atualizar
            </button>
          </div>
        </div>

        {loading && !statement ? (
          <div className="px-6 py-14 text-center text-xs text-muted">
            Carregando lançamentos...
          </div>
        ) : items.length === 0 ? (
          <div className="px-6 py-14 text-center">
            <p className="text-sm font-medium text-ink">Nenhum lançamento registrado</p>
            <p className="mt-1 text-xs text-muted">
              Depósitos, transferências e estornos desta conta aparecerão aqui com saldo
              resultante.
            </p>
          </div>
        ) : (
          <ul className="divide-y divide-line">
            {items.map((item) => {
              const isCredit = item.entryType === "CREDIT";
              const isRefundEntry = item.operationType === "REFUND";
              const isDepositEntry =
                item.operationType === "DEPOSIT" ||
                item.operationType === "INITIAL_BALANCE";
              const transferRefId = item.referenceId ?? null;
              const canRefund = item.refundable && Boolean(transferRefId);

              return (
                <li
                  key={item.entryId}
                  className="flex flex-col justify-between gap-3 px-6 py-4 transition-colors hover:bg-canvas/70 sm:flex-row sm:items-center"
                >
                  <div className="flex items-start gap-3.5">
                    <div
                      className={`mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-lg border ${
                        isRefundEntry
                          ? "border-line bg-canvas text-ink"
                          : isCredit
                          ? "border-accent/25 bg-accent-soft text-accent"
                          : "border-line bg-canvas text-muted"
                      }`}
                    >
                      {isRefundEntry ? (
                        <RotateCcw className="h-3.5 w-3.5" strokeWidth={1.75} />
                      ) : isDepositEntry ? (
                        <PlusCircle className="h-4 w-4" strokeWidth={1.75} />
                      ) : isCredit ? (
                        <ArrowDownLeft className="h-4 w-4" strokeWidth={1.75} />
                      ) : (
                        <ArrowUpRight className="h-4 w-4" strokeWidth={1.75} />
                      )}
                    </div>

                    <div className="space-y-0.5">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="text-sm font-medium text-ink">
                          {item.description}
                        </span>
                        <span
                          className={`rounded px-1.5 py-0.5 text-[10px] font-medium uppercase tracking-wide ${
                            isDepositEntry
                              ? "bg-accent-soft text-accent"
                              : isRefundEntry
                              ? "border border-line bg-canvas text-ink"
                              : isCredit
                              ? "bg-accent-soft text-accent"
                              : "bg-[#F3F3F3] text-muted"
                          }`}
                        >
                          {isDepositEntry
                            ? "Depósito"
                            : isRefundEntry
                            ? "Estorno"
                            : isCredit
                            ? "Crédito"
                            : "Débito"}
                        </span>
                        {item.refunded && (
                          <span className="rounded bg-[#F3F3F3] px-1.5 py-0.5 text-[10px] font-medium uppercase tracking-wide text-muted">
                            Estornada
                          </span>
                        )}
                      </div>
                      <div className="flex flex-wrap items-center gap-2 text-xs text-muted">
                        <span>{formatDateTime(item.createdAt)}</span>
                        <span>·</span>
                        <code className="font-mono text-[11px]">
                          ID {shortenUuid(transferRefId ?? item.entryId)}
                        </code>
                      </div>
                    </div>
                  </div>

                  <div className="flex items-center justify-between gap-3 sm:justify-end">
                    {canRefund && transferRefId && (
                      <button
                        type="button"
                        disabled={refundingId === transferRefId}
                        onClick={() => handleRefund(transferRefId)}
                        className="inline-flex items-center gap-1 rounded-md border border-line bg-surface px-2.5 py-1 text-[11px] font-medium text-muted transition-colors hover:border-accent/40 hover:bg-accent-soft hover:text-accent disabled:opacity-50"
                      >
                        <RotateCcw className="h-3 w-3" strokeWidth={1.75} />
                        {refundingId === transferRefId ? "Estornando..." : "Estornar"}
                      </button>
                    )}

                    <div className="text-right">
                      <div
                        className={`text-sm font-semibold tabular-nums ${
                          isCredit ? "text-accent" : "text-ink"
                        }`}
                      >
                        {isCredit ? "+ " : "- "}
                        {formatBRL(item.amount)}
                      </div>
                      <div className="text-[11px] tabular-nums text-muted">
                        Saldo: {formatBRL(item.balanceAfter)}
                      </div>
                    </div>
                  </div>
                </li>
              );
            })}
          </ul>
        )}

        {/* Rodapé de Paginação */}
        {statement && statement.totalElements > 0 && (
          <div className="flex flex-col items-center justify-between gap-3 border-t border-line bg-canvas/60 px-6 py-3.5 text-xs text-muted sm:flex-row">
            <span>
              Total de{" "}
              <strong className="font-medium text-ink">{statement.totalElements}</strong>{" "}
              {statement.totalElements === 1 ? "lançamento" : "lançamentos"} · Página{" "}
              <strong className="font-medium text-ink">{statement.page + 1}</strong> de{" "}
              <strong className="font-medium text-ink">
                {Math.max(statement.totalPages, 1)}
              </strong>
            </span>

            <div className="flex items-center gap-2">
              <button
                type="button"
                disabled={statement.first || loading}
                onClick={() => setPageIndex((p) => Math.max(0, p - 1))}
                className="pf-btn-secondary px-3 py-1.5 text-xs"
              >
                <ChevronLeft className="h-3.5 w-3.5" strokeWidth={1.75} />
                Anterior
              </button>
              <button
                type="button"
                disabled={statement.last || loading}
                onClick={() => setPageIndex((p) => p + 1)}
                className="pf-btn-secondary px-3 py-1.5 text-xs"
              >
                Próxima
                <ChevronRight className="h-3.5 w-3.5" strokeWidth={1.75} />
              </button>
            </div>
          </div>
        )}
      </section>
    </div>
  );
}
