import { AuthService } from "../features/authentication/auth-service";
import { rememberReturnPath } from "../features/authentication/navigation";

const base = import.meta.env.BASE_URL;
export const auth = new AuthService({
  url:
    import.meta.env.VITE_KEYCLOAK_URL ||
    "https://dams5-02.students.polytech.lange.xyz/auth",
  realm: import.meta.env.VITE_KEYCLOAK_REALM || "flowershop",
  clientId: import.meta.env.VITE_KEYCLOAK_CLIENT_ID || "flowershop-backoffice",
  redirectUri: new URL(`${base}auth/callback`, window.location.origin).href,
});
export function login(locale?: string) {
  rememberReturnPath(base);
  return auth.login(locale);
}
/** API commune pour les rares intégrations qui nécessitent le jeton brut. Ne pas le stocker. */
export const getAccessToken = auth.getAccessToken;
export const logout = auth.logout;
