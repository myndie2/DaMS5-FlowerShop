import Keycloak from "keycloak-js";
import type { KeycloakConfig } from "keycloak-js";

export type AuthStatus = "loading" | "anonymous" | "authenticated" | "error";
export type AuthSnapshot = Readonly<{
  status: AuthStatus;
  username: string;
  roles: readonly string[];
  error?: "initialization" | "expired" | "redirect";
}>;
export class AuthenticationRequiredError extends Error {
  constructor() {
    super("Une connexion est nécessaire pour effectuer cette opération.");
    this.name = "AuthenticationRequiredError";
  }
}
export type AuthSettings = {
  url: string;
  realm: string;
  clientId: string;
  redirectUri: string;
  checkSso?: boolean;
};
export type KeycloakFactory = (settings: KeycloakConfig) => Keycloak;

/** Les jetons restent exclusivement dans l'adaptateur en mémoire. */
export class AuthService {
  private client?: Keycloak;
  private initialization?: Promise<void>;
  private refreshing?: Promise<string>;
  private snapshot: AuthSnapshot = {
    status: "loading",
    username: "",
    roles: [],
  };
  private listeners = new Set<() => void>();

  private settings: AuthSettings;
  private factory: KeycloakFactory;
  constructor(
    settings: AuthSettings,
    factory: KeycloakFactory = (config) => new Keycloak(config),
  ) {
    this.settings = settings;
    this.factory = factory;
  }

  getSnapshot = (): AuthSnapshot => this.snapshot;
  subscribe = (listener: () => void) => {
    this.listeners.add(listener);
    return () => {
      this.listeners.delete(listener);
    };
  };
  private publish(snapshot: AuthSnapshot) {
    this.snapshot = snapshot;
    this.listeners.forEach((listener) => listener());
  }
  private publishSession() {
    const client = this.client;
    if (client?.authenticated && client.token) {
      this.publish({
        status: "authenticated",
        username: String(
          client.tokenParsed?.preferred_username ??
            client.tokenParsed?.name ??
            "",
        ),
        roles: [...(client.realmAccess?.roles ?? [])],
      });
    } else {
      this.publish({ status: "anonymous", username: "", roles: [] });
    }
  }
  initialize = (): Promise<void> => {
    // StrictMode et les appels concurrents ne doivent jamais réinitialiser l'adaptateur.
    this.initialization ??= this.initializeOnce();
    return this.initialization;
  };
  private async initializeOnce() {
    try {
      const url = new URL(this.settings.url!);
      if (
        url.username ||
        url.password ||
        url.search ||
        url.hash ||
        (url.protocol !== "https:" &&
          !(
            url.protocol === "http:" &&
            ["localhost", "127.0.0.1", "[::1]"].includes(url.hostname)
          ))
      ) {
        throw new Error("Invalid identity provider URL");
      }
      const client = this.factory(this.settings);
      this.client = client;
      client.onAuthSuccess = () => this.publishSession();
      client.onAuthRefreshSuccess = () => this.publishSession();
      client.onAuthLogout = () =>
        this.publish({ status: "anonymous", username: "", roles: [] });
      client.onTokenExpired = () => {
        void this.getAccessToken().catch(() => undefined);
      };
      await client.init({
        onLoad: this.settings.checkSso === false ? undefined : "check-sso",
        flow: "standard",
        pkceMethod: "S256",
        checkLoginIframe: false,
        enableLogging: false,
        redirectUri: this.settings.redirectUri,
      });
      this.publishSession();
    } catch {
      this.client?.clearToken();
      this.publish({
        status: "error",
        username: "",
        roles: [],
        error: "initialization",
      });
    }
  }
  login = async (locale?: string): Promise<void> => {
    await this.initialize();
    if (!this.client || this.snapshot.status === "error")
      throw new AuthenticationRequiredError();
    try {
      await this.client.login({
        redirectUri: this.settings.redirectUri,
        locale,
      });
    } catch {
      this.publish({ ...this.snapshot, error: "redirect" });
    }
  };
  logout = async (): Promise<void> => {
    if (!this.client) return;
    try {
      await this.client.logout({ redirectUri: this.settings.redirectUri });
      this.client.clearToken();
      this.publishSession();
    } catch {
      this.publish({ ...this.snapshot, error: "redirect" });
    }
  };
  getAccessToken = async (): Promise<string> => {
    await this.initialize();
    if (!this.client?.authenticated || this.snapshot.status !== "authenticated")
      throw new AuthenticationRequiredError();
    this.refreshing ??= this.refreshToken();
    try {
      return await this.refreshing;
    } finally {
      this.refreshing = undefined;
    }
  };
  private async refreshToken(): Promise<string> {
    const client = this.client!;
    try {
      await client.updateToken(30);
      if (!client.authenticated || !client.token)
        throw new AuthenticationRequiredError();
      this.publishSession();
      return client.token;
    } catch {
      client.clearToken();
      this.publish({
        status: "anonymous",
        username: "",
        roles: [],
        error: "expired",
      });
      throw new AuthenticationRequiredError();
    }
  }
}
