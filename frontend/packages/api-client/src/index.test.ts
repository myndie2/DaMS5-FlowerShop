import { describe, expect, it, vi } from "vitest";
import { ApiError, createApiClient } from "./index";

describe("client Gateway", () => {
  it("conserve le préfixe et transmet méthode, paramètres et corps", async () => {
    const fetcher = vi
      .fn<typeof fetch>()
      .mockResolvedValue(new Response('{"id":42}', { status: 201 }));
    const api = createApiClient({
      baseUrl: "https://example.test/api/v1",
      fetcher,
    });
    const body = JSON.stringify({ name: "Rose" });
    await expect(
      api.request("/products?lang=fr", { method: "POST", body }),
    ).resolves.toEqual({ id: 42 });
    const [url, init] = fetcher.mock.calls[0]!;
    expect(String(url)).toBe("https://example.test/api/v1/products?lang=fr");
    expect(init).toMatchObject({ method: "POST", body, credentials: "omit" });
  });
  it.each([
    "https://evil.test/path",
    "//evil.test/path",
    "../admin",
    "%2e%2e/admin",
  ])("refuse de sortir de la Gateway : %s", async (path) => {
    const fetcher = vi.fn<typeof fetch>();
    const api = createApiClient({
      baseUrl: "https://example.test/api/v1",
      fetcher,
    });
    await expect(api.request(path)).rejects.toThrow();
    expect(fetcher).not.toHaveBeenCalled();
  });
  it.each([
    "file:///tmp/a",
    "https://user:pass@example.test",
    "https://example.test?key=x",
    "https://example.test/#secret",
  ])("refuse une configuration incorrecte : %s", (baseUrl) => {
    expect(() => createApiClient({ baseUrl })).toThrow();
  });
  it("expose le statut sans recopier une réponse sensible", async () => {
    const fetcher = vi
      .fn<typeof fetch>()
      .mockResolvedValue(new Response("secret", { status: 401 }));
    const api = createApiClient({
      baseUrl: "https://example.test/api",
      fetcher,
    });
    await expect(api.request("me")).rejects.toMatchObject({
      status: 401,
      name: "ApiError",
    });
    expect(new ApiError(401).message).not.toContain("secret");
  });
  it("accepte une réponse 204 sans décodage JSON", async () => {
    const fetcher = vi
      .fn<typeof fetch>()
      .mockResolvedValue(new Response(null, { status: 204 }));
    await expect(
      createApiClient({ baseUrl: "https://example.test/api", fetcher }).request(
        "item",
      ),
    ).resolves.toBeUndefined();
  });
  it("transmet les en-têtes et le signal d’annulation", async () => {
    const controller = new AbortController();
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(new Response("{}"));
    await createApiClient({
      baseUrl: "https://example.test/api",
      fetcher,
    }).request("me", {
      headers: { Authorization: "Bearer example" },
      signal: controller.signal,
    });
    expect(fetcher.mock.calls[0]?.[1]).toMatchObject({
      signal: controller.signal,
      headers: { Authorization: "Bearer example" },
    });
  });
  it("propage une panne réseau au code appelant", async () => {
    const fetcher = vi
      .fn<typeof fetch>()
      .mockRejectedValue(new TypeError("Network error"));
    await expect(
      createApiClient({ baseUrl: "https://example.test/api", fetcher }).request(
        "me",
      ),
    ).rejects.toThrow("Network error");
  });
});
