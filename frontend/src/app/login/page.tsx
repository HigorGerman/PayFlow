"use client";

import { useRouter } from "next/navigation";
import { AuthScreen } from "@/components/AuthScreen";
import { saveAuthSession, upsertSavedAccount } from "@/lib/storage";
import { AuthLoginResponse } from "@/lib/types";

export default function LoginPage() {
  const router = useRouter();

  function handleAuthenticated(session: AuthLoginResponse) {
    saveAuthSession(session);
    upsertSavedAccount(session.user, session.accessToken);
    router.push("/conta");
  }

  return <AuthScreen initialMode="login" onAuthenticated={handleAuthenticated} />;
}
