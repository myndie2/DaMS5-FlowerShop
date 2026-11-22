import { describe, expect, it, vi } from "vitest";
import { ApiError, createApiClient } from "./index";
describe("transport authentifié", () => {
  it("attend le jeton actuel et conserve la langue et le corps de la requête", async () => {
    const token = vi.fn().mockResolvedValue("new-access");
    const fetcher = vi.fn<typeof fetch>().mockResolvedValue(new Response("{}"));
    const client = createApiClient({
      baseUrl: "https://gateway.test/api/v1",
      fetcher,
      getAccessToken: token,
      getLanguage: () => "fr",
    });
    await client.request("promotions", {
      method: "POST",
      body: "{}",
      headers: {
        "Content-Type": "application/json",
        Authorization: "Bearer obsolete",
      },
    });
    const init = fetcher.mock.calls[0]![1]!;
    const headers = new Headers(init.headers);
    expect(headers.get("Authorization")).toBe("Bearer new-access");
    expect(headers.get("Accept-Language")).toBe("fr");
    expect(headers.get("Content-Type")).toBe("application/json");
    expect(init).toMatchObject({
      method: "POST",
      body: "{}",
      credentials: "omit",
      redirect: "error",
    });
  });
  it("ne lance pas la requête quand la session ne peut pas être renouvelée", async () => {
    const fetcher = vi.fn<typeof fetch>();
    const client = createApiClient({
      baseUrl: "https://gateway.test/api/v1",
      fetcher,
      getAccessToken: vi.fn().mockRejectedValue(new Error("session expired")),
    });
    await expect(client.request("promotions")).rejects.toThrow(
      "session expired",
    );
    expect(fetcher).not.toHaveBeenCalled();
  });
  it.each([
    "https://evil.test/api/v1",
    "https://user:pass@gateway.test/api/v1/promotions",
    "../admin",
  ])(
    "refuse une destination non autorisée avant de demander le jeton : %s",
    async (path) => {
      const fetcher = vi.fn<typeof fetch>();
      const token = vi.fn();
      const client = createApiClient({
        baseUrl: "https://gateway.test/api/v1",
        fetcher,
        getAccessToken: token,
      });
      await expect(client.request(path)).rejects.toThrow();
      expect(token).not.toHaveBeenCalled();
      expect(fetcher).not.toHaveBeenCalled();
    },
  );
  it("ne rejoue pas automatiquement une écriture refusée avec 401", async () => {
    const fetcher = vi
      .fn<typeof fetch>()
      .mockResolvedValue(new Response("private diagnostic", { status: 401 }));
    const client = createApiClient({
      baseUrl: "https://gateway.test/api/v1",
      fetcher,
      getAccessToken: vi.fn().mockResolvedValue("access"),
    });
    await expect(
      client.request("promotions", { method: "POST", body: "{}" }),
    ).rejects.toBeInstanceOf(ApiError);
    expect(fetcher).toHaveBeenCalledTimes(1);
  });
  it("refuse un jeton vide", async () => {
    const fetcher = vi.fn<typeof fetch>();
    const client = createApiClient({
      baseUrl: "https://gateway.test/api/v1",
      fetcher,
      getAccessToken: vi.fn().mockResolvedValue(""),
    });
    await expect(client.request("promotions")).rejects.toThrow();
    expect(fetcher).not.toHaveBeenCalled();
  });
});
