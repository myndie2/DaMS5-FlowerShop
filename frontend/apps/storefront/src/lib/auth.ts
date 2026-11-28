import { useSyncExternalStore } from "react";
import { AuthService } from "@flowershop/web-auth";

// Le retour se fait sur l'accueil existant, sans nouvelle route serveur.
export const auth = new AuthService({
  url:
    import.meta.env.VITE_KEYCLOAK_URL ||
    "https://dams5-02.students.polytech.lange.xyz/auth",
  realm: import.meta.env.VITE_KEYCLOAK_REALM || "flowershop",
  checkSso: true,
  clientId: import.meta.env.VITE_KEYCLOAK_CLIENT_ID || "flowershop-storefront",
  redirectUri: new URL(import.meta.env.BASE_URL, window.location.origin).href,
});
export function useAuth() {
  const session = useSyncExternalStore(auth.subscribe, auth.getSnapshot);
  return {
    ...session,
    isAuthenticated: session.status === "authenticated",
    isAdmin: session.roles.includes("ADMIN"),
    login: () => {
      sessionStorage.setItem("eden-open-catalogue-after-login", "1");
      return auth.login("fr");
    },
    logout: auth.logout,
  };
}
