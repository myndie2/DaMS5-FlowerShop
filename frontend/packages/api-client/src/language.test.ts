import { expect, it, vi } from "vitest";
import { createApiClient } from "./index";

it("relit la langue à chaque requête et préserve les en-têtes et le signal", async () => {
  let language = "fr";
  const fetcher = vi.fn<typeof fetch>(async () => new Response(null, { status: 204 }));
  const client = createApiClient({
    baseUrl: "https://example.test/api/v1",
    fetcher,
    getLanguage: () => language,
  });
  const signal = new AbortController().signal;
  const headers = new Headers({ "Content-Type": "application/json", "X-Test": "present" });

  for (const code of ["fr", "en", "es", "it"]) {
    language = code;
    await client.request("catalog/products", { headers, signal });
    const [url, init] = fetcher.mock.lastCall!;
    expect(String(url)).toBe("https://example.test/api/v1/catalog/products");
    expect(init?.signal).toBe(signal);
    expect(init?.credentials).toBe("omit");
    expect(new Headers(init?.headers).get("Accept-Language")).toBe(code);
    expect(new Headers(init?.headers).get("Content-Type")).toBe("application/json");
    expect(new Headers(init?.headers).get("X-Test")).toBe("present");
  }
  expect(headers.has("Accept-Language")).toBe(false);
});

it("laisse un Accept-Language explicite prioritaire sans tenir compte de la casse", async () => {
  const fetcher = vi.fn<typeof fetch>(async () => new Response(null, { status: 204 }));
  const client = createApiClient({ baseUrl: "https://example.test/api/v1", fetcher, getLanguage: () => "fr" });
  await client.request("catalog/products", { headers: [["accept-language", "it"]] });
  expect(new Headers(fetcher.mock.lastCall?.[1]?.headers).get("Accept-Language")).toBe("it");
});

it("laisse la langue non définie sans getLanguage", async () => {
  const fetcher = vi.fn<typeof fetch>(async () => new Response(null, { status: 204 }));
  const client = createApiClient({ baseUrl: "https://example.test/api/v1", fetcher });
  await client.request("catalog/products");
  expect(new Headers(fetcher.mock.lastCall?.[1]?.headers).has("Accept-Language")).toBe(false);
});
