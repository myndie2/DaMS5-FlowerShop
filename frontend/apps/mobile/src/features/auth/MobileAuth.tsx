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
  const sessionVersion = useRef(0);
  const refreshing = useRef<Promise<string> | null>(null);
  const [error, setError] = useState("");
  useEffect(() => {
    if (response?.type !== "success" || !request?.codeVerifier || !discovery || processed.current === response.params.code) return;
    processed.current = response.params.code;
    const version = sessionVersion.current;
    void exchangeCodeAsync({ clientId, code: response.params.code, redirectUri, extraParams: { code_verifier: request.codeVerifier } }, discovery)
      .then((value) => {
        if (version !== sessionVersion.current) return;
        sessionVersion.current += 1;
        refreshing.current = null;
        tokenRef.current = value;
        setToken(value);
        setError("");
      })
      .catch(() => {
        if (version === sessionVersion.current) setError("La connexion n’a pas pu être confirmée. Réessayez.");
      });
  }, [response, request, discovery]);

  const login = useCallback(async () => {
    setError("");
    try { await prompt(); }
    catch { setError("Impossible d’ouvrir la connexion. Réessayez."); }
  }, [prompt]);

  const clearSession = useCallback(() => {
    sessionVersion.current += 1;
    refreshing.current = null;
    tokenRef.current = null;
    setToken(null);
  }, []);

  const getAccessToken = useCallback(async () => {
    const current = tokenRef.current;
    if (!current || !discovery) throw new Error("Connexion requise");
    if (!current.shouldRefresh()) return current.accessToken;
    if (refreshing.current) return refreshing.current;
    if (!current.refreshToken) {
      clearSession();
      throw new Error("Session expirée");
    }

    const version = sessionVersion.current;
    refreshing.current = refreshAsync({ clientId, refreshToken: current.refreshToken }, discovery)
      .then((next) => {
        if (version !== sessionVersion.current) throw new Error("Session terminée");
        tokenRef.current = next;
        setToken(next);
        return next.accessToken;
      })
      .catch(() => {
        if (version === sessionVersion.current) clearSession();
        throw new Error("Session expirée");
      })
      .finally(() => {
        if (version === sessionVersion.current) refreshing.current = null;
      });
    return refreshing.current;
  }, [clearSession, discovery]);

  const logout = useCallback(async () => {
    clearSession();
    setError("");
    if (discovery?.endSessionEndpoint) {
      await WebBrowser.openBrowserAsync(`${discovery.endSessionEndpoint}?client_id=${encodeURIComponent(clientId)}`);
    }
  }, [clearSession, discovery]);
  return <Context.Provider value={{ authenticated: Boolean(token), ready: Boolean(request && discovery), error, login, logout, getAccessToken }}>{children}</Context.Provider>;
}
export function useMobileAuth() { const session = useContext(Context); if (!session) throw new Error("MobileAuthProvider absent"); return session; }
