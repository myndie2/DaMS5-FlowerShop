import { describe, expect, it, vi } from "vitest";
import type Keycloak from "keycloak-js";
import { AuthService, AuthenticationRequiredError } from "./auth-service";

function fixture(authenticated = true) {
  const client = {
    authenticated,
    token: authenticated ? "old-access-token" : undefined,
    tokenParsed: { preferred_username: "alice" },
    realmAccess: { roles: ["ADMIN"] },
    init: vi.fn().mockResolvedValue(authenticated),
    login: vi.fn().mockResolvedValue(undefined),
    logout: vi.fn().mockResolvedValue(undefined),
    updateToken: vi.fn().mockResolvedValue(false),
    clearToken: vi.fn(() => {
      client.authenticated = false;
      client.token = undefined;
    }),
  };
  const adapter = client as unknown as Keycloak;
  const factory = vi.fn(() => adapter);
  const service = new AuthService(
    {
      url: "https://identity.test/auth",
      realm: "eden",
      clientId: "backoffice",
      redirectUri: "http://localhost:5173/auth/callback",
    },
    factory,
  );
  return { client, adapter, factory, service };
}
describe("session back-office", () => {
  it("initialise une seule fois en PKCE, même avec plusieurs appelants", async () => {
    const { service, client, factory } = fixture();
    await Promise.all([
      service.initialize(),
      service.initialize(),
      service.initialize(),
    ]);
    expect(factory).toHaveBeenCalledTimes(1);
    expect(client.init).toHaveBeenCalledTimes(1);
    expect(client.init).toHaveBeenCalledWith(
      expect.objectContaining({
        pkceMethod: "S256",
        flow: "standard",
        checkLoginIframe: false,
        enableLogging: false,
      }),
    );
    expect(service.getSnapshot()).toMatchObject({
      status: "authenticated",
      username: "alice",
      roles: ["ADMIN"],
    });
    expect(JSON.stringify(service.getSnapshot())).not.toContain(
      "old-access-token",
    );
  });
  it("refuse un accès API anonyme sans rafraîchir un jeton inexistant", async () => {
    const { service, client } = fixture(false);
    await expect(service.getAccessToken()).rejects.toBeInstanceOf(
      AuthenticationRequiredError,
    );
    expect(client.updateToken).not.toHaveBeenCalled();
  });
  it("partage un seul rafraîchissement concurrent et retourne le nouveau jeton", async () => {
    const { service, client } = fixture();
    await service.initialize();
    let finish!: () => void;
    client.updateToken.mockImplementation(
      () =>
        new Promise((resolve) => {
          finish = () => resolve(true);
        }),
    );
    const first = service.getAccessToken();
    const second = service.getAccessToken();
    await vi.waitFor(() => expect(client.updateToken).toHaveBeenCalledTimes(1));
    client.token = "new-access-token";
    finish();
    await expect(Promise.all([first, second])).resolves.toEqual([
      "new-access-token",
      "new-access-token",
    ]);
    expect(client.updateToken).toHaveBeenCalledWith(30);
  });
  it("efface la session si le renouvellement échoue, sans exposer l’erreur technique", async () => {
    const { service, client } = fixture();
    await service.initialize();
    client.updateToken.mockRejectedValue(new Error("private-refresh-token"));
    await expect(service.getAccessToken()).rejects.toBeInstanceOf(
      AuthenticationRequiredError,
    );
    expect(client.clearToken).toHaveBeenCalledTimes(1);
    expect(service.getSnapshot()).toMatchObject({
      status: "anonymous",
      error: "expired",
    });
    expect(JSON.stringify(service.getSnapshot())).not.toContain(
      "private-refresh-token",
    );
    await expect(service.getAccessToken()).rejects.toBeInstanceOf(
      AuthenticationRequiredError,
    );
    expect(client.updateToken).toHaveBeenCalledTimes(1);
  });
  it("réagit à une déconnexion signalée par l’adaptateur", async () => {
    const { service, client, adapter } = fixture();
    await service.initialize();
    client.authenticated = false;
    client.token = undefined;
    adapter.onAuthLogout?.();
    expect(service.getSnapshot().status).toBe("anonymous");
    await expect(service.getAccessToken()).rejects.toBeInstanceOf(
      AuthenticationRequiredError,
    );
  });
  it("fournit une erreur récupérable lorsque Keycloak est indisponible", async () => {
    const { service, client } = fixture();
    client.init.mockRejectedValue(new Error("private provider response"));
    await expect(service.initialize()).resolves.toBeUndefined();
    expect(service.getSnapshot()).toMatchObject({
      status: "error",
      error: "initialization",
      roles: [],
    });
    expect(JSON.stringify(service.getSnapshot())).not.toContain(
      "private provider response",
    );
  });
  it("redirige connexion et déconnexion vers le callback déclaré", async () => {
    const { service, client } = fixture(false);
    await service.login("fr");
    expect(client.login).toHaveBeenCalledWith({
      locale: "fr",
      redirectUri: "http://localhost:5173/auth/callback",
    });
    await service.logout();
    expect(client.logout).toHaveBeenCalledWith({
      redirectUri: "http://localhost:5173/auth/callback",
    });
    expect(service.getSnapshot().status).toBe("anonymous");
  });
  it("n’envoie pas d’authentification vers un fournisseur HTTP externe", async () => {
    const { factory } = fixture();
    const service = new AuthService(
      {
        url: "http://identity.test",
        realm: "eden",
        clientId: "backoffice",
        redirectUri: "http://localhost:5173/auth/callback",
      },
      factory,
    );
    await service.initialize();
    expect(factory).not.toHaveBeenCalled();
    expect(service.getSnapshot().status).toBe("error");
  });
});

it("permet à l’accueil public de traiter un callback sans imposer de redirection SSO", async () => {
  const { client, factory } = fixture(false);
  const service = new AuthService(
    {
      url: "https://identity.test/auth",
      realm: "eden",
      clientId: "storefront",
      redirectUri: "http://localhost:5174/hello/",
      checkSso: false,
    },
    factory,
  );
  await service.initialize();
  expect(client.init).toHaveBeenCalledWith(
    expect.objectContaining({ onLoad: undefined, pkceMethod: "S256" }),
  );
  expect(service.getSnapshot().status).toBe("anonymous");
});
