import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { createApiClient, createProductAdminClient } from "@flowershop/api-client";
import { createI18n, I18nextProvider } from "@flowershop/i18n";
import { afterEach, expect, it, vi } from "vitest";
import { ReferencePage } from "./ReferencePage";

afterEach(cleanup);

async function setup(kind: "categories" | "attributes" | "vats", fetcher: typeof fetch) {
  const i18n = await createI18n("fr");
  const transport = createApiClient({
    baseUrl: "https://gateway.test/api/v1", fetcher,
    getAccessToken: async () => "admin", getLanguage: () => "fr",
  });
  render(<I18nextProvider i18n={i18n}><ReferencePage kind={kind} client={createProductAdminClient(transport)} /></I18nextProvider>);
}

it("crée une catégorie avec les quatre traductions et permet de retrouver la catégorie inactive", async () => {
  const codes = ["fr", "en", "es", "it"];
  const rows = [
    { categoryId: "existing", name: "Bouquets", active: true },
    { categoryId: "archived", name: "Plantes anciennes", active: false },
  ];
  const fetcher = vi.fn<typeof fetch>().mockImplementation(async (input, init) => {
    const url = new URL(String(input));
    if (url.pathname.endsWith("/languages")) return Response.json(codes.map((code) => ({ languageId: code, code, name: code })));
    if (init?.method === "POST") {
      expect(url.pathname).toBe("/api/v1/catalog/categories");
      expect(JSON.parse(String(init.body))).toEqual({
        translations: codes.map((code) => ({ languageId: code, name: "Plantes " + code })),
      });
      rows.push({ categoryId: "plants", name: "Plantes fr", active: true });
      return Response.json({ categoryId: "plants" }, { status: 201 });
    }
    expect(url.pathname + url.search).toBe("/api/v1/catalog/categories?includeInactive=true");
    return Response.json(rows);
  });
  await setup("categories", fetcher);
  await screen.findByText(/Bouquets/);
  fireEvent.click(screen.getByRole("button", { name: "Créer" }));
  for (const code of codes) {
    fireEvent.change(await screen.findByRole("textbox", { name: `Nom (${code.toUpperCase()})` }), { target: { value: "Plantes " + code } });
  }
  fireEvent.click(screen.getByRole("button", { name: "Enregistrer" }));
  await screen.findByText(/Plantes fr.*Actif/);
  expect(screen.getByText(/Plantes anciennes.*Inactif/)).toBeTruthy();
  fireEvent.change(screen.getByRole("searchbox"), { target: { value: "plantes" } });
  expect(screen.queryByText(/Bouquets/)).toBeNull();
});

it("demande la confirmation avant suppression d’un attribut et conserve le refus métier", async () => {
  const fetcher = vi.fn<typeof fetch>().mockImplementation(async (input, init) => {
    const url = new URL(String(input));
    if (init?.method === "DELETE") {
      expect(url.pathname).toBe("/api/v1/catalog/attributes/color");
      return Response.json({ code: "ATTRIBUTE_IN_USE", error: "Cannot delete attribute used by active variants" }, { status: 400 });
    }
    return Response.json([{ attributeId: "color", code: "COLOR", name: "Couleur", active: true }]);
  });
  await setup("attributes", fetcher);
  fireEvent.click(await screen.findByRole("button", { name: "Supprimer" }));
  expect(fetcher.mock.calls.filter(([, init]) => init?.method === "DELETE")).toHaveLength(0);
  fireEvent.click(within(screen.getByRole("form")).getByRole("button", { name: /Confirmer/ }));
  expect((await screen.findByRole("alert")).textContent).toMatch(/utilisé par une variante active/);
  expect(screen.getByText(/Couleur · COLOR/)).toBeTruthy();
  expect(fetcher.mock.calls.filter(([, init]) => init?.method === "DELETE")).toHaveLength(1);
});

it("demande confirmation avant de modifier un taux de TVA et transmet 100 comme nombre JSON", async () => {
  let rate = 20;
  const fetcher = vi.fn<typeof fetch>().mockImplementation(async (input, init) => {
    const url = new URL(String(input));
    if (init?.method === "PUT") {
      expect(url.pathname + url.search).toBe("/api/v1/catalog/vats/vat?expectedVersion=0");
      expect(JSON.parse(String(init.body))).toEqual({ label: "Standard", country: "FR", rate: 100 });
      rate = 100;
      return Response.json({ vatId: "vat", label: "Standard", rate, country: "FR", version: 1 });
    }
    return Response.json([{ vatId: "vat", label: "Standard", rate, country: "FR", version: rate === 20 ? 0 : 1 }]);
  });
  await setup("vats", fetcher);
  fireEvent.click(await screen.findByRole("button", { name: "Modifier" }));
  fireEvent.change(screen.getByRole("spinbutton"), { target: { value: "100.01" } });
  expect(screen.getByRole("button", { name: "Enregistrer" }).matches(":disabled")).toBe(true);
  fireEvent.change(screen.getByRole("spinbutton"), { target: { value: "100" } });
  fireEvent.click(screen.getByRole("button", { name: "Enregistrer" }));
  expect(fetcher).toHaveBeenCalledTimes(1);
  fireEvent.click(screen.getByRole("button", { name: /Confirmer/ }));
  await screen.findByText(/Standard.*100/);
  expect(fetcher).toHaveBeenCalledTimes(3);
});


it("conserve le brouillon TVA après conflit et exige une confirmation à la révision relue", async () => {
  const vat = { vatId: "vat", label: "Standard", rate: 20, country: "FR", version: 0 };
  const versions: Array<string | null> = [];
  const fetcher = vi.fn<typeof fetch>().mockImplementation(async (input, init) => {
    const url = new URL(String(input));
    if (init?.method === "PUT") {
      versions.push(url.searchParams.get("expectedVersion"));
      if (versions.length === 1) return Response.json({ code: "VERSION_CONFLICT" }, { status: 409 });
      return Response.json({ ...vat, version: 2, rate: 23 });
    }
    return Response.json(url.pathname.endsWith("/vat") ? { ...vat, version: 1, rate: 25 } : [vat]);
  });
  await setup("vats", fetcher);
  fireEvent.click(await screen.findByRole("button", { name: "Modifier" }));
  fireEvent.change(screen.getByRole("spinbutton"), { target: { value: "23" } });
  fireEvent.click(screen.getByRole("button", { name: "Enregistrer" }));
  fireEvent.click(screen.getByRole("button", { name: "Confirmer" }));
  await screen.findByRole("alert");
  fireEvent.click(screen.getByRole("button", { name: "Vérifier l’état serveur" }));
  await screen.findByText(/25 % · Version 1/);
  expect((screen.getByRole("spinbutton") as HTMLInputElement).value).toBe("23");
  expect(versions).toEqual(["0"]);
  fireEvent.click(screen.getByRole("button", { name: "Enregistrer" }));
  fireEvent.click(screen.getByRole("button", { name: "Confirmer" }));
  await screen.findByRole("button", { name: "Modifier" });
  expect(versions).toEqual(["0", "1"]);
});

it("garde les autres traductions lors d’une sauvegarde par langue et confirme l’abandon", async () => {
  const writes: unknown[] = [];
  const fetcher = vi.fn<typeof fetch>().mockImplementation(async (input, init) => {
    const url = new URL(String(input));
    if (url.pathname.endsWith("/languages")) return Response.json(["fr", "en"].map((code) => ({ languageId: code, code, name: code })));
    if (init?.method === "PUT") {
      writes.push(JSON.parse(String(init.body)));
      return Response.json({ categoryId: "cat" });
    }
    const category = { categoryId: "cat", name: "Bouquets", active: true };
    return Response.json(url.pathname.endsWith("/cat") ? category : [category]);
  });
  await setup("categories", fetcher);
  fireEvent.click(await screen.findByRole("button", { name: "Modifier" }));
  fireEvent.change(await screen.findByRole("textbox", { name: "Nom (FR)" }), { target: { value: "Brouillon FR" } });
  fireEvent.change(screen.getByRole("combobox"), { target: { value: "1" } });
  fireEvent.change(screen.getByRole("textbox", { name: "Nom (EN)" }), { target: { value: "Draft EN" } });
  expect(screen.getByText(/Seule la traduction EN/)).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "Enregistrer" }));
  await screen.findByText("Traduction EN enregistrée.");
  expect(writes).toEqual([{ languageId: "en", name: "Draft EN" }]);
  fireEvent.change(screen.getByRole("combobox"), { target: { value: "0" } });
  expect((screen.getByRole("textbox", { name: "Nom (FR)" }) as HTMLInputElement).value).toBe("Brouillon FR");
  fireEvent.click(screen.getByRole("button", { name: "Annuler" }));
  fireEvent.click(within(screen.getByRole("alertdialog")).getByRole("button", { name: "Rester et conserver" }));
  expect((screen.getByRole("textbox", { name: "Nom (FR)" }) as HTMLInputElement).value).toBe("Brouillon FR");
});
