"use client";

import { FormEvent, useCallback, useEffect, useState } from "react";
import {
  ArrowDownLeft,
  ArrowRight,
  ArrowUpRight,
  Check,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  Copy,
  PlusCircle,
  RefreshCw,
  RotateCcw,
  Search,
  ShieldCheck,
  Store,
} from "lucide-react";
import {
  ApiProblemError,
  createTransfer,
  depositToWallet,
  getWallet,
  listLedger,
  lookupUserByKey,
  refundTransfer,
} from "@/lib/api";
import {
  formatBRL,
  formatDateTime,
  formatDocument,
  generateIdempotencyKey,
  parseCurrencyInput,
  shortenUuid,
} from "@/lib/format";
import {
  AuthLoginResponse,
  LedgerEntryItem,
  PageResponse,
  UserLookupResponse,
  WalletResponse,
} from "@/lib/types";
import { AccountBadge } from "./AccountBadge";
import { ProblemAlert } from "./ProblemAlert";

interface RealFintechAppProps {
  session: AuthLoginResponse;
  onUnauthorized: () => void;
}

export function RealFintechApp({ session, onUnauthorized }: RealFintechAppProps) {
  const { user, accessToken } = session;
  const isMerchant = user.accountType === "MERCHANT";

  const [wallet, setWallet] = useState<WalletResponse | null>(null);
  const [loadingWallet, setLoadingWallet] = useState(true);

  const [actionTab, setActionTab] = useState<"transfer" | "deposit">(
    isMerchant ? "deposit" : "transfer"
  );

  // Depósito
  const [depositInput, setDepositInput] = useState("");
  const [depositing, setDepositing] = useState(false);
  const [feedbackBanner, setFeedbackBanner] = useState<string | null>(null);

  // Transferência por Chave com Confirmação de Destinatário
  const [recipientKey, setRecipientKey] = useState("");
  const [amountInput, setAmountInput] = useState("");
  const [lookingUp, setLookingUp] = useState(false);
  const [recipientPreview, setRecipientPreview] =
    useState<UserLookupResponse | null>(null);
  const [previewAmount, setPreviewAmount] = useState<number | null>(null);
  const [pendingIdempotencyKey, setPendingIdempotencyKey] = useState<string>("");
  const [confirmingTransfer, setConfirmingTransfer] = useState(false);

  // Extrato Contábil (Ledger) & Estorno
  const [pageIndex, setPageIndex] = useState(0);
  const [statement, setStatement] =
    useState<PageResponse<LedgerEntryItem> | null>(null);
  const [loadingStatement, setLoadingStatement] = useState(true);
  const [confirmRefundId, setConfirmRefundId] = useState<string | null>(null);
  const [refundingId, setRefundingId] = useState<string | null>(null);

  const [copiedKey, setCopiedKey] = useState<"email" | "doc" | null>(null);
  const [error, setError] = useState<ApiProblemError | null>(null);

  const handleApiError = useCallback(
    (err: unknown) => {
      if (err instanceof ApiProblemError) {
        if (err.status === 401) {
          onUnauthorized();
          return;
        }
        setError(err);
      }
    },
    [onUnauthorized]
  );

  const refreshAll = useCallback(async () => {
    setLoadingWallet(true);
    setLoadingStatement(true);
    try {
      const [walletData, ledgerData] = await Promise.all([
        getWallet(user.id, accessToken),
        listLedger(user.id, accessToken, pageIndex, 7),
      ]);
      setWallet(walletData);
      setStatement(ledgerData);
    } catch (err) {
      handleApiError(err);
    } finally {
      setLoadingWallet(false);
      setLoadingStatement(false);
    }
  }, [user.id, accessToken, pageIndex, handleApiError]);

  useEffect(() => {
    refreshAll();
  }, [refreshAll]);

  async function copyReceiveKey(type: "email" | "doc", value: string) {
    try {
      await navigator.clipboard.writeText(value);
      setCopiedKey(type);
      setTimeout(() => setCopiedKey((prev) => (prev === type ? null : prev)), 1800);
    } catch {
      // ignore
    }
  }

  async function executeDeposit(amount: number) {
    setError(null);
    setFeedbackBanner(null);
    setDepositing(true);
    try {
      await depositToWallet(user.id, amount, accessToken);
      setDepositInput("");
      setFeedbackBanner(`Depósito de ${formatBRL(amount)} creditado na sua conta.`);
      setPageIndex(0);
      await refreshAll();
    } catch (err) {
      handleApiError(err);
    } finally {
      setDepositing(false);
    }
  }

  async function handleDepositForm(e: FormEvent) {
    e.preventDefault();
    const parsed = parseCurrencyInput(depositInput);
    if (parsed === null || parsed <= 0) {
      setError(
        new ApiProblemError(400, {
          title: "Valor inválido",
          detail: "Informe um valor de depósito maior que R$ 0,00.",
          errorCode: "INVALID_AMOUNT",
        })
      );
      return;
    }
    await executeDeposit(parsed);
  }

  async function handlePreviewRecipient(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setFeedbackBanner(null);

    if (!recipientKey.trim()) {
      setError(
        new ApiProblemError(400, {
          title: "Informe a chave do destinatário",
          detail: "Digite o e-mail, CPF ou CNPJ de quem vai receber.",
          errorCode: "INVALID_LOOKUP_KEY",
        })
      );
      return;
    }

    const parsedAmount = parseCurrencyInput(amountInput);
    if (parsedAmount === null || parsedAmount <= 0) {
      setError(
        new ApiProblemError(400, {
          title: "Valor inválido",
          detail: "Informe um valor de transferência maior que R$ 0,00.",
          errorCode: "INVALID_AMOUNT",
        })
      );
      return;
    }

    setLookingUp(true);
    try {
      const found = await lookupUserByKey(recipientKey.trim(), accessToken);
      if (found.id === user.id) {
        setError(
          new ApiProblemError(422, {
            title: "Auto-transferência não permitida",
            detail: "A chave informada pertence à sua própria conta.",
            errorCode: "SELF_TRANSFER_NOT_ALLOWED",
          })
        );
        return;
      }
      setRecipientPreview(found);
      setPreviewAmount(parsedAmount);
      setPendingIdempotencyKey(generateIdempotencyKey());
    } catch (err) {
      handleApiError(err);
    } finally {
      setLookingUp(false);
    }
  }

  async function handleConfirmTransfer() {
    if (!recipientPreview || !previewAmount || !pendingIdempotencyKey) return;
    setError(null);
    setFeedbackBanner(null);
    setConfirmingTransfer(true);

    try {
      const result = await createTransfer(
        {
          payeeKey: recipientKey.trim(),
          amount: previewAmount,
        },
        pendingIdempotencyKey,
        accessToken
      );

      const recipientName = recipientPreview.fullName;
      setRecipientPreview(null);
      setPreviewAmount(null);
      setRecipientKey("");
      setAmountInput("");
      setFeedbackBanner(
        `Transferência de ${formatBRL(result.data.amount)} enviada para ${recipientName}.`
      );
      setPageIndex(0);
      await refreshAll();
    } catch (err) {
      handleApiError(err);
    } finally {
      setConfirmingTransfer(false);
    }
  }

  async function handleConfirmRefund(transferId: string) {
    setError(null);
    setFeedbackBanner(null);
    setRefundingId(transferId);
    try {
      const refunded = await refundTransfer(transferId, accessToken);
      setConfirmRefundId(null);
      setFeedbackBanner(
        `Estorno de ${formatBRL(refunded.amount)} concluído com sucesso.`
      );
      await refreshAll();
    } catch (err) {
      handleApiError(err);
    } finally {
      setRefundingId(null);
    }
  }

  const items = statement?.content ?? [];

  return (
    <div className="space-y-6">
      {/* Cabeçalho de Saldo e Chaves de Recebimento */}
      <section className="pf-card p-6 sm:p-7">
        <div className="flex flex-col justify-between gap-6 md:flex-row md:items-center">
          <div className="space-y-2">
            <div className="flex flex-wrap items-center gap-2.5">
              <span className="text-xs font-medium uppercase tracking-wider text-muted">
                Saldo em conta
              </span>
              <AccountBadge type={user.accountType} highlighted />
            </div>
            <div className="text-3xl font-semibold tracking-tight text-ink tabular-nums sm:text-4xl">
              {loadingWallet && !wallet
                ? "Carregando..."
                : formatBRL(wallet?.balance ?? user.balance)}
            </div>
            <p className="text-xs text-muted">
              Titular: <strong className="font-medium text-ink">{user.fullName}</strong>
            </p>
          </div>

          {/* Minhas chaves para receber */}
          <div className="rounded-xl border border-line bg-canvas p-4 md:min-w-[300px]">
            <div className="mb-2 flex items-center justify-between">
              <span className="text-[11px] font-medium uppercase tracking-wider text-muted">
                Minhas chaves para receber
              </span>
              <button
                type="button"
                onClick={refreshAll}
                title="Atualizar dados"
                className="inline-flex items-center gap-1 text-[11px] font-medium text-muted transition-colors hover:text-accent"
              >
                <RefreshCw
                  className={`h-3 w-3 ${loadingWallet ? "animate-spin text-accent" : ""}`}
                />
                Atualizar
              </button>
            </div>
            <div className="space-y-1.5 text-xs">
              <div className="flex items-center justify-between gap-3">
                <span className="truncate text-ink">{user.email}</span>
                <button
                  type="button"
                  onClick={() => copyReceiveKey("email", user.email)}
                  className="inline-flex shrink-0 items-center gap-1 text-[11px] font-medium text-muted hover:text-accent"
                >
                  {copiedKey === "email" ? (
                    <>
                      <Check className="h-3 w-3 text-accent" />
                      <span className="text-accent">Copiado</span>
                    </>
                  ) : (
                    <>
                      <Copy className="h-3 w-3" />
                      <span>Copiar</span>
                    </>
                  )}
                </button>
              </div>
              <div className="flex items-center justify-between gap-3">
                <span className="font-mono text-[11px] text-muted">
                  {formatDocument(user.document)}
                </span>
                <button
                  type="button"
                  onClick={() => copyReceiveKey("doc", user.document)}
                  className="inline-flex shrink-0 items-center gap-1 text-[11px] font-medium text-muted hover:text-accent"
                >
                  {copiedKey === "doc" ? (
                    <>
                      <Check className="h-3 w-3 text-accent" />
                      <span className="text-accent">Copiado</span>
                    </>
                  ) : (
                    <>
                      <Copy className="h-3 w-3" />
                      <span>Copiar</span>
                    </>
                  )}
                </button>
              </div>
            </div>
          </div>
        </div>
      </section>

      <ProblemAlert error={error} onDismiss={() => setError(null)} />

      {feedbackBanner && (
        <div className="flex items-center justify-between gap-3 rounded-xl border border-line bg-surface px-4 py-3 text-xs text-ink">
          <div className="flex items-center gap-2.5">
            <CheckCircle2 className="h-4 w-4 shrink-0 text-accent" strokeWidth={1.75} />
            <span>{feedbackBanner}</span>
          </div>
          <button
            type="button"
            onClick={() => setFeedbackBanner(null)}
            className="text-muted hover:text-ink"
          >
            Fechar
          </button>
        </div>
      )}

      {/* Área Principal: Operações (Esquerda) + Extrato com Estorno (Direita) */}
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        {/* Coluna de Operações */}
        <section className="pf-card p-6 lg:col-span-5">
          <div className="mb-5 grid grid-cols-2 rounded-lg border border-line bg-canvas p-1">
            <button
              type="button"
              onClick={() => {
                setActionTab("transfer");
                setError(null);
              }}
              className={`rounded-md py-2 text-xs font-medium transition-colors ${
                actionTab === "transfer"
                  ? "bg-surface text-ink shadow-sm"
                  : "text-muted hover:text-ink"
              }`}
            >
              Transferir por chave
            </button>
            <button
              type="button"
              onClick={() => {
                setActionTab("deposit");
                setError(null);
              }}
              className={`rounded-md py-2 text-xs font-medium transition-colors ${
                actionTab === "deposit"
                  ? "bg-surface text-ink shadow-sm"
                  : "text-muted hover:text-ink"
              }`}
            >
              Depositar
            </button>
          </div>

          {actionTab === "transfer" ? (
            isMerchant ? (
              <div className="rounded-xl border border-line bg-canvas p-5 text-xs leading-relaxed text-muted">
                <div className="mb-2 flex items-center gap-2 font-semibold text-ink">
                  <Store className="h-4 w-4 text-accent" strokeWidth={1.75} />
                  <span>Conta Lojista (MERCHANT)</span>
                </div>
                <p>
                  Contas lojistas são exclusivas para <strong>recebimento de vendas</strong>{" "}
                  via chave e-mail ou CNPJ. Para devolver valores a um cliente, utilize o
                  botão <strong>Estornar</strong> diretamente no item recebido ao lado.
                </p>
              </div>
            ) : recipientPreview && previewAmount !== null ? (
              /* Etapa 2: Confirmação do Destinatário antes de enviar */
              <div className="space-y-4">
                <div className="rounded-xl border border-accent/30 bg-accent-soft p-4">
                  <div className="flex items-center gap-2 text-xs font-semibold text-accent">
                    <ShieldCheck className="h-4 w-4" strokeWidth={1.75} />
                    <span>Confirme quem vai receber</span>
                  </div>

                  <div className="mt-3 space-y-2.5 rounded-lg border border-accent/15 bg-surface p-3.5 text-xs">
                    <div>
                      <span className="text-[11px] text-muted">Destinatário</span>
                      <p className="mt-0.5 text-sm font-semibold text-ink">
                        {recipientPreview.fullName}
                      </p>
                    </div>
                    <div className="flex items-center justify-between border-t border-line pt-2">
                      <span className="text-muted">Documento</span>
                      <span className="font-mono text-ink">
                        {recipientPreview.maskedDocument}
                      </span>
                    </div>
                    <div className="flex items-center justify-between">
                      <span className="text-muted">Tipo de conta</span>
                      <AccountBadge type={recipientPreview.accountType} />
                    </div>
                    <div className="flex items-center justify-between">
                      <span className="text-muted">Chave informada</span>
                      <span className="truncate font-mono text-[11px] text-ink">
                        {recipientKey.trim()}
                      </span>
                    </div>
                    <div className="flex items-center justify-between border-t border-line pt-2.5">
                      <span className="font-medium text-muted">Valor a enviar</span>
                      <span className="text-base font-semibold tabular-nums text-accent">
                        {formatBRL(previewAmount)}
                      </span>
                    </div>
                  </div>
                </div>

                <div className="flex gap-2.5">
                  <button
                    type="button"
                    disabled={confirmingTransfer}
                    onClick={() => {
                      setRecipientPreview(null);
                      setPreviewAmount(null);
                    }}
                    className="pf-btn-secondary flex-1"
                  >
                    Alterar
                  </button>
                  <button
                    type="button"
                    disabled={confirmingTransfer}
                    onClick={handleConfirmTransfer}
                    className="pf-btn-primary flex-[2]"
                  >
                    {confirmingTransfer ? "Enviando..." : "Confirmar transferência"}
                    <ArrowUpRight className="h-4 w-4" strokeWidth={2} />
                  </button>
                </div>
              </div>
            ) : (
              /* Etapa 1: Digitar Chave (E-mail ou CPF/CNPJ) + Valor */
              <form onSubmit={handlePreviewRecipient} className="space-y-4">
                <div>
                  <label htmlFor="real-payee-key" className="pf-label">
                    Chave do destinatário (e-mail, CPF ou CNPJ)
                  </label>
                  <div className="relative">
                    <input
                      id="real-payee-key"
                      type="text"
                      required
                      value={recipientKey}
                      onChange={(e) => setRecipientKey(e.target.value)}
                      placeholder="Ex: loja@dominio.com ou 12.345.678/0001-99"
                      className="pf-input pr-9"
                    />
                    <Search
                      className="pointer-events-none absolute right-3 top-3 h-4 w-4 text-muted"
                      strokeWidth={1.75}
                    />
                  </div>
                </div>

                <div>
                  <label htmlFor="real-transfer-amount" className="pf-label">
                    Valor da transferência (R$)
                  </label>
                  <input
                    id="real-transfer-amount"
                    type="text"
                    inputMode="decimal"
                    required
                    value={amountInput}
                    onChange={(e) => setAmountInput(e.target.value)}
                    placeholder="0,00"
                    className="pf-input text-base font-medium tabular-nums"
                  />
                </div>

                <button
                  type="submit"
                  disabled={lookingUp}
                  className="pf-btn-primary w-full"
                >
                  {lookingUp ? "Consultando chave..." : "Continuar e conferir destinatário"}
                  <ArrowRight className="h-4 w-4" strokeWidth={2} />
                </button>
              </form>
            )
          ) : (
            /* Aba de Depósito */
            <div className="space-y-4">
              <p className="text-xs text-muted">
                Adicione saldo instantaneamente na sua carteira digital.
              </p>

              <div className="flex flex-wrap gap-2">
                {[50, 100, 500].map((preset) => (
                  <button
                    key={preset}
                    type="button"
                    disabled={depositing}
                    onClick={() => executeDeposit(preset)}
                    className="rounded-lg border border-line bg-canvas px-3 py-1.5 text-xs font-medium text-ink tabular-nums transition-colors hover:border-accent/40 hover:bg-accent-soft hover:text-accent disabled:opacity-50"
                  >
                    + {formatBRL(preset)}
                  </button>
                ))}
              </div>

              <form onSubmit={handleDepositForm} className="space-y-4">
                <div>
                  <label htmlFor="real-deposit-amount" className="pf-label">
                    Outro valor (R$)
                  </label>
                  <input
                    id="real-deposit-amount"
                    type="text"
                    inputMode="decimal"
                    value={depositInput}
                    onChange={(e) => setDepositInput(e.target.value)}
                    placeholder="Ex: 200,00"
                    className="pf-input tabular-nums"
                  />
                </div>
                <button
                  type="submit"
                  disabled={depositing || !depositInput.trim()}
                  className="pf-btn-primary w-full"
                >
                  <PlusCircle className="h-4 w-4" strokeWidth={2} />
                  {depositing ? "Creditando..." : "Confirmar depósito"}
                </button>
              </form>
            </div>
          )}
        </section>

        {/* Coluna de Extrato Paginado com Botão de Estorno */}
        <section className="pf-card flex flex-col justify-between overflow-hidden lg:col-span-7">
          <div>
            <div className="flex items-center justify-between border-b border-line px-6 py-5">
              <div>
                <h2 className="text-base font-semibold text-ink">
                  Extrato contábil (Ledger)
                </h2>
                <p className="mt-0.5 text-xs text-muted">
                  Partidas dobradas imutáveis: depósitos, transferências e estornos.
                </p>
              </div>
              <span className="rounded-full border border-line bg-canvas px-2.5 py-0.5 text-xs text-muted">
                {statement?.totalElements ?? 0}{" "}
                {(statement?.totalElements ?? 0) === 1 ? "lançamento" : "lançamentos"}
              </span>
            </div>

            {loadingStatement && !statement ? (
              <div className="px-6 py-16 text-center text-xs text-muted">
                Carregando extrato...
              </div>
            ) : items.length === 0 ? (
              <div className="px-6 py-16 text-center">
                <p className="text-sm font-medium text-ink">Sem movimentações ainda</p>
                <p className="mt-1 text-xs text-muted">
                  Seus depósitos, pagamentos, recebimentos e estornos serão listados aqui.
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
                  const isConfirmingThis =
                    transferRefId !== null && confirmRefundId === transferRefId;
                  const isRefundingThis =
                    transferRefId !== null && refundingId === transferRefId;

                  return (
                    <li
                      key={item.entryId}
                      className="flex flex-col justify-between gap-3 px-6 py-4 transition-colors hover:bg-canvas/60 sm:flex-row sm:items-center"
                    >
                      <div className="flex items-start gap-3">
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

                            {isDepositEntry ? (
                              <span className="rounded bg-accent-soft px-1.5 py-0.5 text-[10px] font-medium uppercase tracking-wide text-accent">
                                Depósito
                              </span>
                            ) : isRefundEntry ? (
                              <span className="rounded border border-line bg-canvas px-1.5 py-0.5 text-[10px] font-medium uppercase tracking-wide text-ink">
                                Estorno
                              </span>
                            ) : item.refunded ? (
                              <span className="rounded border border-line bg-[#F3F3F3] px-1.5 py-0.5 text-[10px] font-medium uppercase tracking-wide text-muted">
                                Estornada
                              </span>
                            ) : null}
                          </div>

                          <div className="flex flex-wrap items-center gap-2 text-xs text-muted">
                            <span>{formatDateTime(item.createdAt)}</span>
                            <span>·</span>
                            <code className="font-mono text-[11px]">
                              {shortenUuid(transferRefId ?? item.entryId)}
                            </code>
                          </div>
                        </div>
                      </div>

                      <div className="flex flex-wrap items-center justify-between gap-3 sm:justify-end">
                        {canRefund && transferRefId && (
                          <div>
                            {isConfirmingThis ? (
                              <div className="flex items-center gap-1.5">
                                <button
                                  type="button"
                                  disabled={isRefundingThis}
                                  onClick={() => handleConfirmRefund(transferRefId)}
                                  className="rounded-md bg-accent px-2.5 py-1 text-[11px] font-medium text-white transition-colors hover:bg-accent-hover disabled:opacity-50"
                                >
                                  {isRefundingThis ? "Estornando..." : "Confirmar"}
                                </button>
                                <button
                                  type="button"
                                  disabled={isRefundingThis}
                                  onClick={() => setConfirmRefundId(null)}
                                  className="rounded-md border border-line bg-surface px-2 py-1 text-[11px] text-muted hover:text-ink"
                                >
                                  Cancelar
                                </button>
                              </div>
                            ) : (
                              <button
                                type="button"
                                onClick={() => setConfirmRefundId(transferRefId)}
                                className="inline-flex items-center gap-1 rounded-md border border-line bg-surface px-2.5 py-1 text-[11px] font-medium text-muted transition-colors hover:border-accent/40 hover:bg-accent-soft hover:text-accent"
                              >
                                <RotateCcw className="h-3 w-3" strokeWidth={1.75} />
                                Estornar
                              </button>
                            )}
                          </div>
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
          </div>

          {statement && statement.totalPages > 1 && (
            <div className="flex items-center justify-between border-t border-line bg-canvas/60 px-6 py-3 text-xs text-muted">
              <span>
                Página <strong className="text-ink">{statement.page + 1}</strong> de{" "}
                <strong className="text-ink">{statement.totalPages}</strong>
              </span>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  disabled={statement.first || loadingStatement}
                  onClick={() => setPageIndex((p) => Math.max(0, p - 1))}
                  className="pf-btn-secondary px-2.5 py-1 text-xs"
                >
                  <ChevronLeft className="h-3.5 w-3.5" />
                  Anterior
                </button>
                <button
                  type="button"
                  disabled={statement.last || loadingStatement}
                  onClick={() => setPageIndex((p) => p + 1)}
                  className="pf-btn-secondary px-2.5 py-1 text-xs"
                >
                  Próxima
                  <ChevronRight className="h-3.5 w-3.5" />
                </button>
              </div>
            </div>
          )}
        </section>
      </div>
    </div>
  );
}
