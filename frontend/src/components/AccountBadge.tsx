import { AccountType } from "@/lib/types";

interface AccountBadgeProps {
  type: AccountType;
  highlighted?: boolean;
}

export function AccountBadge({ type, highlighted = false }: AccountBadgeProps) {
  if (type === "MERCHANT") {
    return (
      <span className="inline-flex items-center rounded-md border border-line bg-[#F5F5F5] px-2 py-0.5 text-[11px] font-medium tracking-wide text-muted">
        MERCHANT · Lojista
      </span>
    );
  }

  return (
    <span
      className={`inline-flex items-center rounded-md border px-2 py-0.5 text-[11px] font-medium tracking-wide ${
        highlighted
          ? "border-accent/25 bg-accent-soft text-accent"
          : "border-line bg-surface text-ink"
      }`}
    >
      COMMON · Comum
    </span>
  );
}
