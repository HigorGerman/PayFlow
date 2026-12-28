import Link from "next/link";
import { ArrowLeft } from "lucide-react";

export default function NotFoundPage() {
  return (
    <div className="pf-card mx-auto max-w-md px-6 py-14 text-center">
      <span className="rounded-md border border-accent/25 bg-accent-soft px-2.5 py-1 font-mono text-xs font-medium text-accent">
        404
      </span>
      <h1 className="mt-4 text-lg font-semibold text-ink">Página não encontrada</h1>
      <p className="mt-1.5 text-xs leading-relaxed text-muted">
        O endereço acessado não existe na interface do PayFlow. Utilize a navegação acima
        ou retorne para a Tela Inicial.
      </p>
      <div className="mt-6">
        <Link href="/" className="pf-btn-primary">
          <ArrowLeft className="h-4 w-4" strokeWidth={2} />
          Voltar para a Tela Inicial
        </Link>
      </div>
    </div>
  );
}
