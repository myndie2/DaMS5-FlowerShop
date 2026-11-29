import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { createApiClient, createProductAdminClient } from "@flowershop/api-client";
import { createI18n, I18nextProvider } from "@flowershop/i18n";
import { afterEach, expect, it, vi } from "vitest";
import { VariantImages, VariantPricePreparation } from "./VariantResources";

afterEach(cleanup);

async function setup(Component: typeof VariantImages | typeof VariantPricePreparation, fetcher: typeof fetch, kind?: "stock") {
  const i18n = await createI18n("fr");
  const transport = createApiClient({
    baseUrl: "https://gateway.test/api/v1", fetcher,
    getAccessToken: async () => "admin", getLanguage: () => "fr",
  });
  render(<I18nextProvider i18n={i18n}>
    <Component kind={kind} productId="product" variantId="variant" sku="ROSE" client={createProductAdminClient(transport)} close={vi.fn()} />
  </I18nextProvider>);
}

it("importe un multipart authentifié puis réordonne les images selon le contrat Gateway", async () => {
  const image = (imageId: string, position: number) => ({ imageId, variantId: "variant", position,
    url: `https://images.test/${imageId}.png`, sizeBytes: 4, contentType: "image/png", createdAt: "2026-11-28T00:00:00Z" });
  let images = [image("first", 0)];
  const fetcher = vi.fn<typeof fetch>().mockImplementation(async (input, init) => {
    const url = new URL(String(input));
    expect(url.pathname).toMatch(/^\/api\/v1\/catalog\/variants\/variant\/images/);
    expect(new Headers(init?.headers).get("Authorization")).toBe("Bearer admin");
    if (init?.method === "GET") {
      expect(url.searchParams.get("includeInactive")).toBe("true");
      return Response.json(images);
    }
    if (init?.method === "POST") {
      expect((init.body as FormData).get("file")).toBeInstanceOf(File);
      expect(new Headers(init.headers).has("Content-Type")).toBe(false);
      images = [...images, image("second", 1)];
      return Response.json(images[1], { status: 201 });
    }
    expect([init?.method, url.pathname, init?.body]).toEqual([
      "PUT", "/api/v1/catalog/variants/variant/images/order", '{"imageIds":["second","first"]}',
    ]);
    images = [image("second", 0), image("first", 1)];
    return new Response(null, { status: 204 });
  });
  await setup(VariantImages, fetcher);
  await screen.findByRole("img", { name: "ROSE — image 1" });
  const input = new File(["test"], "rose.png", { type: "image/png" });
  fireEvent.change(screen.getByLabelText("Importer une image"), { target: { files: [input] } });
  fireEvent.click(screen.getByRole("button", { name: "Importer une image" }));
  await screen.findByRole("img", { name: "ROSE — image 2" });
  const main = screen.getAllByRole("button", { name: "Définir comme image principale" });
  fireEvent.click(main[1]!);
  await waitFor(() => expect(screen.getByRole("img", { name: "ROSE — image 1" }).getAttribute("src")).toBe("https://images.test/second.png"));
  expect(fetcher.mock.calls.map(([, init]) => init?.method)).toEqual(["GET", "POST", "GET", "PUT", "GET"]);
});

it("prépare le prix d’une variante inactive et utilise la version retournée par le serveur", async () => {
  const price = { variantId: "variant", amountHt: 5, amountTtc: 6, vatId: "vat", vatRate: 20,
    currency: "EUR", updatedAt: "2026-11-28T00:00:00Z", version: 7 };
  const fetcher = vi.fn<typeof fetch>().mockImplementation(async (input, init) => {
    const url = new URL(String(input));
    if (init?.method === "GET") {
      expect(url.pathname + url.search).toBe("/api/v1/catalog/products/product/variants/prices?includeInactive=true");
      return Response.json([price]);
    }
    expect([init?.method, url.pathname, init?.body]).toEqual([
      "PUT", "/api/v1/catalog/variants/variant/price", '{"amountHt":7.5,"expectedVersion":7}',
    ]);
    return Response.json({ ...price, amountHt: 7.5, amountTtc: 9, version: 8 });
  });
  await setup(VariantPricePreparation, fetcher);
  expect((await screen.findByRole("textbox") as HTMLInputElement).value).toBe("5");
  fireEvent.change(screen.getByRole("textbox"), { target: { value: "7,50" } });
  fireEvent.click(screen.getByRole("button", { name: "Enregistrer" }));
  await screen.findByText("Enregistrement effectué.");
  expect(screen.getByText(/version\s*:\s*8/i)).toBeTruthy();
  expect(screen.getByText(/9,00/)).toBeTruthy();
  expect(fetcher).toHaveBeenCalledTimes(2);
});


it("initialise puis modifie le stock d’une variante inactive avec la révision du stock", async () => {
  const fetcher = vi.fn<typeof fetch>().mockImplementation(async (input, init) => {
    const path = new URL(String(input)).pathname;
    if (init?.method === "GET") {
      expect(path).toBe("/api/v1/catalog/products/product/variants/stocks");
      return Response.json([{ variantId: "variant", sku: "ROSE", active: false, available: false,
        initialized: false, quantity: null, version: null, updatedAt: null }]);
    }
    expect(path).toBe("/api/v1/catalog/variants/variant/stock");
    if (init?.method === "POST") {
      expect(init.body).toBe('{"quantity":0}');
      return Response.json({ variantId: "variant", quantity: 0, version: 0, available: false }, { status: 201 });
    }
    expect(init?.method).toBe("PUT");
    expect(init?.body).toBe('{"quantity":4,"expectedVersion":0}');
    return Response.json({ variantId: "variant", quantity: 4, version: 1, available: false });
  });
  await setup(VariantPricePreparation, fetcher, "stock");
  const quantity = await screen.findByRole("textbox", { name: "Quantité" });
  fireEvent.change(quantity, { target: { value: "0" } });
  fireEvent.click(screen.getByRole("button", { name: "Enregistrer" }));
  await screen.findByText("Données serveur : 0 · Version : 0");
  fireEvent.change(quantity, { target: { value: "4" } });
  fireEvent.click(screen.getByRole("button", { name: "Enregistrer" }));
  await screen.findByText("Données serveur : 4 · Version : 1");
});
