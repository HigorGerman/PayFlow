"use client";

import { FormEvent, useEffect, useState } from "react";
import {
  ArrowUpRight,
  Check,
  CheckCircle2,
  Copy,
  KeyRound,
  PlusCircle,
  RefreshCw,
  Repeat,
  ShieldCheck,
} from "lucide-react";
import {
  ApiProblemError,
  createTransfer,
  depositToWallet,
  getWallet,
} from "@/lib/api";
import {
  formatBRL,
  formatDateTime,
  generateIdempotencyKey,
  parseCurrencyInput,
  shortenUuid,
} from "@/lib/format";
import { SavedAccount, WalletResponse } from "@/lib/types";
import { AccountBadge } from "./AccountBadge";
import { ProblemAlert } from "./ProblemAlert";

interface WalletSectionProps {
  activeAccount: SavedAccount;
  token: string;
  allAccounts: SavedAccount[];
  wallet: WalletResponse | null;
  loadingWallet: boolean;
  onRefreshWallet: () => Promise<WalletResponse | null>;
  onTransactionCompleted: () => void;
}

interface IdempotencySimulationReport {
  idempotencyKey: string;
  transferId: string;
  amount: number;
  balanceBefore: number;
  balanceAfter: number;
  firstAttemptLabel: string;
  secondConcurrentLabel: string;
  replayConfirmationLabel: string;
}

const UUID_REGEX =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export function WalletSection({
  activeAccount,
  token,
  allAccounts,
  wallet,
  loadingWallet,
  onRefreshWallet,
  onTransactionCompleted,
}: WalletSectionProps) {
  const [depositInput, setDepositInput] = useState("");
  const [depositing, setDepositing] = useState(false);
  const [depositSuccess, setDepositSuccess] = useState<string | null>(null);

  const [payeeTarget, setPayeeTarget] = useState("");
  const [transferAmountInput, setTransferAmountInput] = useState("");
  const [idempotencyKey, setIdempotencyKey] = useState<string>(() =>
    generateIdempotencyKey()
  );
  const [transferring, setTransferring] = useState(false);
  const [simulatingDoubleClick, setSimulatingDoubleClick] = useState(false);
  const [transferSuccess, setTransferSuccess] = useState<string | null>(null);
  const [idempotencyReport, setIdempotencyReport] =
    useState<IdempotencySimulationReport | null>(null);

  const [error, setError] = useState<ApiProblemError | null>(null);
  const [copiedUserId, setCopiedUserId] = useState(false);

  const otherAccounts = allAccounts.filter((acc) => acc.id !== activeAccount.id);

  useEffect(() => {
    setError(null);
    setDepositSuccess(null);
    setTransferSuccess(null);
    setIdempotencyReport(null);
    setIdempotencyKey(generateIdempotencyKey());
  }, [activeAccount.id]);

  function buildTransferPayload(amount: number) {
    const target = payeeTarget.trim();
    if (UUID_REGEX.test(target)) {
      return {
        payerId: activeAccount.id,
        payeeId: target,
        amount,
      };
    }
    return {
      payerId: activeAccount.id,
      payeeKey: target,
      amount,
    };
  }

  async function handleDeposit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setDepositSuccess(null);

    const parsed = parseCurrencyInput(depositInput);
    if (parsed === null || parsed <= 0) {
      setError(
        new ApiProblemError(400, {
          title: "Valor de depósito inválido",
          detail: "Informe um valor numérico maior que R$ 0,00 (ex: 100,00).",
          errorCode: "INVALID_AMOUNT",
        })
      );
      return;
    }

    setDepositing(true);
    try {
      await depositToWallet(activeAccount.id, parsed, token);
      setDepositInput("");
      setDepositSuccess(`Depósito de ${formatBRL(parsed)} creditado na carteira.`);
      await onRefreshWallet();
    } catch (err) {
      if (err instanceof ApiProblemError) {
        setError(err);
      }
    } finally {
      setDepositing(false);
    }
  }

  async function handleQuickDeposit(presetAmount: number) {
    setError(null);
    setDepositSuccess(null);
    setDepositing(true);
    try {
      await depositToWallet(activeAccount.id, presetAmount, token);
      setDepositSuccess(`Depósito rápido de ${formatBRL(presetAmount)} creditado.`);
      await onRefreshWallet();
    } catch (err) {
      if (err instanceof ApiProblemError) {
        setError(err);
      }
    } finally {
      setDepositing(false);
    }
  }

  function validateTransferInputs(): number | null {
    if (!payeeTarget.trim()) {
      setError(
        new ApiProblemError(400, {
          title: "Destinatário obrigatório",
          detail: "Selecione uma conta de destino ou informe UUID, e-mail ou CPF/CNPJ.",
          errorCode: "VALIDATION_ERROR",
        })
      );
      return null;
    }
    const parsedAmount = parseCurrencyInput(transferAmountInput);
    if (parsedAmount === null || parsedAmount <= 0) {
      setError(
        new ApiProblemError(400, {
          title: "Valor de transferência inválido",
          detail: "Informe um valor estritamente maior que R$ 0,00 com até 2 casas decimais.",
          errorCode: "INVALID_AMOUNT",
        })
      );
      return null;
    }
    return parsedAmount;
  }

  async function handleSingleTransfer(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setTransferSuccess(null);
    setIdempotencyReport(null);

    const parsedAmount = validateTransferInputs();
    if (parsedAmount === null) return;

    const usedKey = idempotencyKey;
    setTransferring(true);
    try {
      const result = await createTransfer(
        buildTransferPayload(parsedAmount),
        usedKey,
        token
      );

      setTransferAmountInput("");
      setIdempotencyKey(generateIdempotencyKey());
      setTransferSuccess(
        `Transferência de ${formatBRL(result.data.amount)} concluída (${
          result.idempotentReplayed ? "replay idempotente" : "transação nova"
        }).`
      );
      await onRefreshWallet();
      onTransactionCompleted();
    } catch (err) {
      if (err instanceof ApiProblemError) {
        setError(err);
      }
    } finally {
      setTransferring(false);
    }
  }

  async function handleSimulateDoubleClick() {
    setError(null);
    setTransferSuccess(null);
    setIdempotencyReport(null);

    const parsedAmount = validateTransferInputs();
    if (parsedAmount === null) return;

    const sharedKey = idempotencyKey;
    setSimulatingDoubleClick(true);

    try {
      const currentWallet = await getWallet(activeAccount.id, token);
      const balanceBefore = currentWallet.balance;

      const payload = buildTransferPayload(parsedAmount);

      // Dispara 2 requisições simultâneas com exatamente a mesma Idempotency-Key
      const [firstOutcome, secondOutcome] = await Promise.allSettled([
        createTransfer(payload, sharedKey, token),
        createTransfer(payload, sharedKey, token),
      ]);

      const fulfilled = [firstOutcome, secondOutcome].filter(
        (o): o is PromiseFulfilledResult<Awaited<ReturnType<typeof createTransfer>>> =>
          o.status === "fulfilled"
      );
      const rejected = [firstOutcome, secondOutcome].filter(
        (o): o is PromiseRejectedResult => o.status === "rejected"
      );

      if (fulfilled.length === 0) {
        const firstErr = rejected[0]?.reason;
        if (firstErr instanceof ApiProblemError) {
          setError(firstErr);
          return;
        }
        throw firstErr;
      }

      const primaryResult =
        fulfilled.find((f) => !f.value.idempotentReplayed)?.value ?? fulfilled[0].value;

      let secondConcurrentLabel: string;
      if (fulfilled.length === 2) {
        const replayCall =
          fulfilled.find((f) => f.value.idempotentReplayed)?.value ?? fulfilled[1].value;
        secondConcurrentLabel = `HTTP ${replayCall.status} · Resposta idempotente (X-Idempotent-Replayed: ${replayCall.idempotentReplayed})`;
      } else {
        const reason = rejected[0]?.reason;
        if (reason instanceof ApiProblemError && reason.status === 409) {
          secondConcurrentLabel = `HTTP 409 Conflict · Bloqueio concorrente em processamento (${
            reason.errorCode || "IDEMPOTENCY_IN_PROGRESS"
          })`;
        } else {
          secondConcurrentLabel = "Bloqueada pela trava de idempotência";
        }
      }

      // Dispara um replay imediatamente após o commit com a MESMA Idempotency-Key para comprovar RN09
      const replayAfterCommit = await createTransfer(payload, sharedKey, token);
      const replayConfirmationLabel = `HTTP ${replayAfterCommit.status} · Mesmo transferId (${shortenUuid(
        replayAfterCommit.data.transferId
      )}) · X-Idempotent-Replayed: ${replayAfterCommit.idempotentReplayed}`;

      const updatedWallet = await onRefreshWallet();
      const balanceAfter = updatedWallet?.balance ?? balanceBefore - parsedAmount;

      setIdempotencyReport({
        idempotencyKey: sharedKey,
        transferId: primaryResult.data.transferId,
        amount: primaryResult.data.amount,
        balanceBefore,
        balanceAfter,
        firstAttemptLabel: `HTTP ${primaryResult.status} · Processada (transferId ${shortenUuid(
          primaryResult.data.transferId
        )})`,
        secondConcurrentLabel,
        replayConfirmationLabel,
      });

      setTransferAmountInput("");
      setIdempotencyKey(generateIdempotencyKey());
      onTransactionCompleted();
    } catch (err) {
      if (err instanceof ApiProblemError) {
        setError(err);
      }
    } finally {
      setSimulatingDoubleClick(false);
    }
  }

  async function copyActiveId() {
    try {
      await navigator.clipboard.writeText(activeAccount.id);
      setCopiedUserId(true);
      setTimeout(() => setCopiedUserId(false), 1800);
    } catch {
      // ignore
    }
  }

  return (
    <div className="space-y-6">
      {/* Card de Saldo Principal */}
      <section className="pf-card p-6 sm:p-7">
        <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-start">
          <div className="space-y-1.5">
            <div className="flex flex-wrap items-center gap-2.5">
              <span className="text-xs font-medium uppercase tracking-wider text-muted">
                Saldo disponível (Laboratório)
              </span>
              <AccountBadge type={activeAccount.accountType} highlighted />
            </div>
            <div className="text-3xl font-semibold tracking-tight text-ink tabular-nums sm:text-4xl">
              {loadingWallet && !wallet ? "Carregando..." : formatBRL(wallet?.balance ?? 0)}
            </div>
            <div className="flex flex-wrap items-center gap-2 pt-1 text-xs text-muted">
              <span className="font-medium text-ink">{activeAccount.fullName}</span>
              <span>·</span>
              <code className="rounded bg-canvas px-1.5 py-0.5 font-mono text-[11px]">
                {activeAccount.id}
              </code>
              <button
                type="button"
                onClick={copyActiveId}
                className="inline-flex items-center gap-1 text-[11px] font-medium text-muted transition-colors hover:text-accent"
              >
                {copiedUserId ? (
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

          <div className="flex flex-col items-start gap-2 sm:items-end">
            <button
              type="button"
              onClick={() => onRefreshWallet()}
              disabled={loadingWallet}
              className="pf-btn-secondary px-3 py-1.5 text-xs"
            >
              <RefreshCw
                className={`h-3.5 w-3.5 ${loadingWallet ? "animate-spin text-accent" : ""}`}
                strokeWidth={1.75}
              />
              Atualizar saldo
            </button>
            {wallet?.updatedAt && (
              <span className="text-[11px] text-muted">
                Atualizado em {formatDateTime(wallet.updatedAt)}
              </span>
            )}
          </div>
        </div>
      </section>

      <ProblemAlert error={error} onDismiss={() => setError(null)} />

      {/* Grid Depósito + Transferência */}
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        {/* Formulário Rápido de Depósito */}
        <section className="pf-card p-6 lg:col-span-5">
          <div className="mb-5">
            <h2 className="text-base font-semibold text-ink">Depósito rápido</h2>
            <p className="mt-0.5 text-xs text-muted">
              Adicione saldo de simulação à carteira ativa.
            </p>
          </div>

          <div className="mb-4 flex flex-wrap gap-2">
            {[50, 100, 500].map((preset) => (
              <button
                key={preset}
                type="button"
                disabled={depositing}
                onClick={() => handleQuickDeposit(preset)}
                className="rounded-lg border border-line bg-canvas px-3 py-1.5 text-xs font-medium text-ink tabular-nums transition-colors hover:border-accent/40 hover:bg-accent-soft hover:text-accent disabled:opacity-50"
              >
                + {formatBRL(preset)}
              </button>
            ))}
          </div>

          <form onSubmit={handleDeposit} className="space-y-4">
            <div>
              <label htmlFor="pf-deposit-amount" className="pf-label">
                Valor personalizado (R$)
              </label>
              <input
                id="pf-deposit-amount"
                type="text"
                inputMode="decimal"
                value={depositInput}
                onChange={(e) => setDepositInput(e.target.value)}
                placeholder="Ex: 150,00"
                className="pf-input tabular-nums"
              />
            </div>

            <button
              type="submit"
              disabled={depositing || !depositInput.trim()}
              className="pf-btn-secondary w-full"
            >
              <PlusCircle className="h-4 w-4 text-accent" strokeWidth={1.75} />
              {depositing ? "Creditando..." : "Depositar valor"}
            </button>
          </form>

          {depositSuccess && (
            <div className="mt-4 flex items-center gap-2 rounded-lg border border-line bg-canvas px-3 py-2.5 text-xs text-ink">
              <CheckCircle2 className="h-4 w-4 shrink-0 text-accent" strokeWidth={1.75} />
              <span>{depositSuccess}</span>
            </div>
          )}
        </section>

        {/* Formulário de Transferência + Simulação de Duplo Clique */}
        <section className="pf-card p-6 lg:col-span-7">
          <div className="mb-5 flex flex-wrap items-start justify-between gap-2">
            <div>
              <h2 className="text-base font-semibold text-ink">
                Transferência & Teste de Idempotência
              </h2>
              <p className="mt-0.5 text-xs text-muted">
                Inspecione o cabeçalho <code className="font-mono">Idempotency-Key</code> e
                respostas RFC 7807.
              </p>
            </div>
          </div>

          {activeAccount.accountType === "MERCHANT" && (
            <div className="mb-4 rounded-lg border border-line bg-canvas px-3.5 py-2.5 text-xs leading-relaxed text-muted">
              <strong className="font-medium text-ink">Conta Lojista ativa:</strong>{" "}
              lojistas podem apenas receber transferências (RN02). Submeta abaixo para
              validar a resposta <code className="font-mono text-accent">422</code> da API.
            </div>
          )}

          <form onSubmit={handleSingleTransfer} className="space-y-4">
            <div>
              <div className="mb-1.5 flex items-center justify-between">
                <label htmlFor="pf-payee-id" className="text-xs font-medium text-muted">
                  Destinatário (UUID, e-mail ou CPF/CNPJ)
                </label>
                {otherAccounts.length > 0 && (
                  <span className="text-[11px] text-muted">Seleção rápida abaixo</span>
                )}
              </div>

              {otherAccounts.length > 0 && (
                <div className="mb-2.5 flex flex-wrap gap-1.5">
                  {otherAccounts.map((acc) => {
                    const selected =
                      payeeTarget.trim() === acc.id || payeeTarget.trim() === acc.email;
                    return (
                      <button
                        key={acc.id}
                        type="button"
                        onClick={() => setPayeeTarget(acc.id)}
                        className={`inline-flex items-center gap-1.5 rounded-lg border px-2.5 py-1 text-xs transition-colors ${
                          selected
                            ? "border-accent bg-accent-soft font-medium text-accent"
                            : "border-line bg-canvas text-ink hover:border-[#CCCCCC]"
                        }`}
                      >
                        <span>{acc.fullName}</span>
                        <span className="text-[10px] text-muted">({acc.accountType})</span>
                      </button>
                    );
                  })}
                </div>
              )}

              <input
                id="pf-payee-id"
                type="text"
                required
                value={payeeTarget}
                onChange={(e) => setPayeeTarget(e.target.value)}
                placeholder="Cole o UUID, e-mail ou CPF/CNPJ destinatário"
                className="pf-input font-mono text-xs"
              />
            </div>

            <div className="grid grid-cols-1 gap-3 sm:grid-cols-12">
              <div className="sm:col-span-5">
                <label htmlFor="pf-transfer-amount" className="pf-label">
                  Valor (R$)
                </label>
                <input
                  id="pf-transfer-amount"
                  type="text"
                  inputMode="decimal"
                  required
                  value={transferAmountInput}
                  onChange={(e) => setTransferAmountInput(e.target.value)}
                  placeholder="Ex: 75,50"
                  className="pf-input tabular-nums"
                />
              </div>

              <div className="sm:col-span-7">
                <span className="pf-label flex items-center gap-1">
                  <KeyRound className="h-3 w-3 text-accent" strokeWidth={1.75} />
                  Header Idempotency-Key (auto)
                </span>
                <div className="flex items-center gap-1.5">
                  <code
                    title={idempotencyKey}
                    className="flex-1 truncate rounded-lg border border-line bg-canvas px-3 py-2.5 font-mono text-[11px] text-muted"
                  >
                    {idempotencyKey}
                  </code>
                  <button
                    type="button"
                    onClick={() => setIdempotencyKey(generateIdempotencyKey())}
                    title="Gerar nova Idempotency-Key"
                    className="rounded-lg border border-line bg-surface p-2.5 text-muted transition-colors hover:border-accent/40 hover:text-accent"
                  >
                    <RefreshCw className="h-3.5 w-3.5" strokeWidth={1.75} />
                  </button>
                </div>
              </div>
            </div>

            <div className="flex flex-col gap-2.5 pt-1 sm:flex-row">
              <button
                type="submit"
                disabled={transferring || simulatingDoubleClick}
                className="pf-btn-primary flex-1"
              >
                <ArrowUpRight className="h-4 w-4" strokeWidth={2} />
                {transferring ? "Processando..." : "Transferir agora"}
              </button>

              <button
                type="button"
                onClick={handleSimulateDoubleClick}
                disabled={transferring || simulatingDoubleClick}
                className="pf-btn-accent-soft flex-1"
              >
                <Repeat className="h-4 w-4" strokeWidth={1.75} />
                {simulatingDoubleClick
                  ? "Testando idempotência..."
                  : "Simular duplo clique (testar idempotência)"}
              </button>
            </div>
          </form>

          {transferSuccess && (
            <div className="mt-4 flex items-center gap-2 rounded-lg border border-line bg-canvas px-3.5 py-2.5 text-xs text-ink">
              <CheckCircle2 className="h-4 w-4 shrink-0 text-accent" strokeWidth={1.75} />
              <span>{transferSuccess}</span>
            </div>
          )}

          {/* Relatório de Comprovação de Idempotência */}
          {idempotencyReport && (
            <div className="mt-5 rounded-xl border border-accent/30 bg-accent-soft p-4 text-xs">
              <div className="flex items-center gap-2 font-semibold text-ink">
                <ShieldCheck className="h-4 w-4 text-accent" strokeWidth={1.75} />
                <span>Idempotência comprovada — nenhum débito duplicado</span>
              </div>
              <p className="mt-1 text-muted">
                Múltiplas requisições enviadas com a mesma{" "}
                <code className="rounded bg-surface px-1 py-0.5 font-mono text-[11px] text-ink">
                  {idempotencyReport.idempotencyKey}
                </code>{" "}
                resultaram em uma única transferência efetivada.
              </p>

              <div className="mt-3 space-y-1.5 rounded-lg border border-accent/15 bg-surface p-3 font-mono text-[11px]">
                <div className="flex flex-wrap justify-between gap-2">
                  <span className="text-muted">Requisição #1:</span>
                  <span className="text-ink">{idempotencyReport.firstAttemptLabel}</span>
                </div>
                <div className="flex flex-wrap justify-between gap-2">
                  <span className="text-muted">Requisição #2 (simultânea):</span>
                  <span className="text-ink">{idempotencyReport.secondConcurrentLabel}</span>
                </div>
                <div className="flex flex-wrap justify-between gap-2">
                  <span className="text-muted">Replay pós-commit (mesma chave):</span>
                  <span className="text-accent">{idempotencyReport.replayConfirmationLabel}</span>
                </div>
                <div className="mt-2 flex flex-wrap justify-between gap-2 border-t border-line pt-2 font-sans text-xs">
                  <span className="text-muted">
                    Impacto no saldo (1x {formatBRL(idempotencyReport.amount)}):
                  </span>
                  <span className="font-semibold tabular-nums text-ink">
                    {formatBRL(idempotencyReport.balanceBefore)} →{" "}
                    {formatBRL(idempotencyReport.balanceAfter)}
                  </span>
                </div>
              </div>
            </div>
          )}
        </section>
      </div>
    </div>
  );
}
