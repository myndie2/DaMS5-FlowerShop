import { createContext, useCallback, useContext, useEffect, useRef, useState, type PropsWithChildren } from "react";
import { Platform } from "react-native";
import { exchangeCodeAsync, makeRedirectUri, refreshAsync, useAuthRequest, useAutoDiscovery, type TokenResponse } from "expo-auth-session";
import * as WebBrowser from "expo-web-browser";

WebBrowser.maybeCompleteAuthSession();
const issuer = process.env.EXPO_PUBLIC_KEYCLOAK_ISSUER || "https://dams5-02.students.polytech.lange.xyz/auth/realms/flowershop";
const clientId = process.env.EXPO_PUBLIC_KEYCLOAK_CLIENT_ID || "flowershop-mobile";
const redirectUri = Platform.OS === "web" ? makeRedirectUri() : "flowershop://auth/callback";
type Session = { authenticated: boolean; ready: boolean; error: string; login: () => Promise<void>; logout: () => Promise<void>; getAccessToken: () => Promise<string> };
const Context = createContext<Session | null>(null);
export function MobileAuthProvider({ children }: PropsWithChildren) {
  const discovery = useAutoDiscovery(issuer);
  const [request, response, prompt] = useAuthRequest({ clientId, redirectUri, scopes: ["openid", "profile", "email"], usePKCE: true }, discovery);
  const [token, setToken] = useState<TokenResponse | null>(null);
  const tokenRef = useRef<TokenResponse | null>(null);
  const processed = useRef("");
  const [error, setError] = useState("");
  useEffect(() => { tokenRef.current = token; }, [token]);
  useEffect(() => {
    if (response?.type !== "success" || !request?.codeVerifier || !discovery || processed.current === response.params.code) return;
    processed.current = response.params.code;
    void exchangeCodeAsync({ clientId, code: response.params.code, redirectUri, extraParams: { code_verifier: request.codeVerifier } }, discovery)
      .then((value) => { tokenRef.current = value; setToken(value); setError(""); })
      .catch(() => setError("La connexion n’a pas pu être confirmée. Réessayez."));
  }, [response, request, discovery]);
  const login = useCallback(async () => { setError(""); try { await prompt(); } catch { setError("Impossible d’ouvrir la connexion. Réessayez."); } }, [prompt]);
  const getAccessToken = useCallback(async () => {
    const current = tokenRef.current;
    if (!current || !discovery) throw new Error("Connexion requise");
    if (current.shouldRefresh()) {
      if (!current.refreshToken) { tokenRef.current = null; setToken(null); throw new Error("Session expirée"); }
      try { const next = await refreshAsync({ clientId, refreshToken: current.refreshToken }, discovery); tokenRef.current = next; setToken(next); return next.accessToken; }
      catch { tokenRef.current = null; setToken(null); throw new Error("Session expirée"); }
    }
    return current.accessToken;
  }, [discovery]);
  const logout = useCallback(async () => { tokenRef.current = null; setToken(null); setError(""); if (discovery?.endSessionEndpoint) await WebBrowser.openBrowserAsync(`${discovery.endSessionEndpoint}?client_id=${encodeURIComponent(clientId)}`); }, [discovery]);
  return <Context.Provider value={{ authenticated: Boolean(token), ready: Boolean(request && discovery), error, login, logout, getAccessToken }}>{children}</Context.Provider>;
}
export function useMobileAuth() { const session = useContext(Context); if (!session) throw new Error("MobileAuthProvider absent"); return session; }
