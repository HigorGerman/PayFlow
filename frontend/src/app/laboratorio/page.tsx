"use client";

import { BackendStatusBanner } from "@/components/BackendStatusBanner";
import { LabWorkspace } from "@/components/LabWorkspace";

export default function LaboratorioPage() {
  return (
    <div className="space-y-5">
      <div>
        <BackendStatusBanner />
      </div>
      <LabWorkspace />
    </div>
  );
}
