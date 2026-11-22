import { useSyncExternalStore } from "react";
import { auth, login, logout, getAccessToken } from "../../lib/auth";

export function useAuth() {
  const session = useSyncExternalStore(auth.subscribe, auth.getSnapshot);
  return {
    ...session,
    isAuthenticated: session.status === "authenticated",
    hasRole: (role: string) => session.roles.includes(role),
    login,
    logout,
    getAccessToken,
  };
}
