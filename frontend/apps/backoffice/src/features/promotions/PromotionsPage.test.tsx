import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { createApiClient, createPromotionAdminClient, type PromotionInput } from "@flowershop/api-client";
import { createI18n, I18nextProvider } from "@flowershop/i18n";
import { afterEach, expect, it, vi } from "vitest";
import { PromotionsPage } from "./PromotionsPage";

afterEach(cleanup);

async function show(client?: ReturnType<typeof createPromotionAdminClient>) {
  const i18n = await createI18n("fr");
  render(<I18nextProvider i18n={i18n}><PromotionsPage client={client} /></I18nextProvider>);
}

it("affiche le prérequis de connexion sans client administrateur", async () => {
  await show();
  expect(screen.getByText("Connectez-vous avec un compte administrateur pour gérer les promotions.")).toBeTruthy();
  expect(screen.queryByRole("button", { name: "Créer une promotion" })).toBeNull();
});

it("crée, modifie et supprime une promotion via la Gateway avec le jeton de la session", async () => {
  const history: string[] = [];
  const fetcher: typeof fetch = async (url, init) => {
    const method = init?.method ?? "GET";
    const headers = new Headers(init?.headers);
    expect(headers.get("Authorization")).toBe("Bearer jeton-de-test");
    expect(init?.credentials).toBe("omit");
    const path = new URL(String(url)).pathname;
    history.push(method + " " + path);
    if (method === "GET") return Response.json([]);
    if (method === "DELETE") return new Response(null, { status: 204 });
    const input = JSON.parse(String(init?.body)) as PromotionInput;
    expect(input.productIds).toEqual([]);
    expect(new Date(input.endDate).getTime()).toBeGreaterThan(new Date(input.startDate).getTime());
    return Response.json({ ...input, promotionId: "promotion-1" });
  };
  const token = vi.fn(async () => "jeton-de-test");
  await show(createPromotionAdminClient(createApiClient({ baseUrl: "https://example.test/api/v1", fetcher, getAccessToken: token })));
  fireEvent.click(await screen.findByRole("button", { name: "Créer une promotion" }));
  fireEvent.change(screen.getByLabelText("Code"), { target: { value: "EDEN" } });
  fireEvent.change(screen.getByLabelText("Valeur"), { target: { value: "10" } });
  fireEvent.change(screen.getByLabelText("Début"), { target: { value: "2027-01-01T09:00" } });
  fireEvent.change(screen.getByLabelText("Fin"), { target: { value: "2027-01-02T09:00" } });
  fireEvent.click(screen.getByRole("button", { name: "Enregistrer" }));
  expect(await screen.findByRole("rowheader", { name: "EDEN" })).toBeTruthy();

  fireEvent.click(screen.getByRole("button", { name: "Modifier" }));
  fireEvent.change(screen.getByLabelText("Code"), { target: { value: "EDEN20" } });
  fireEvent.click(screen.getByRole("button", { name: "Enregistrer" }));
  expect(await screen.findByRole("rowheader", { name: "EDEN20" })).toBeTruthy();

  fireEvent.click(screen.getByRole("button", { name: "Supprimer" }));
  fireEvent.click(screen.getByRole("button", { name: "Confirmer la suppression" }));
  expect(await screen.findByText("Aucune promotion.")).toBeTruthy();

  const path = "/api/v1/promotion/admin/promotions";
  expect(history).toEqual(["GET " + path, "POST " + path, "PUT " + path + "/promotion-1", "DELETE " + path + "/promotion-1"]);
  expect(token).toHaveBeenCalledTimes(4);
});

it("affiche le refus et désactive la création si l’API refuse l’accès", async () => {
  const fetcher: typeof fetch = async () => new Response(null, { status: 403 });
  await show(createPromotionAdminClient(
    createApiClient({ baseUrl: "https://example.test/api/v1", fetcher, getAccessToken: async () => "jeton-de-test" }),
  ));
  expect(await screen.findByRole("alert")).toBeTruthy();
  expect(screen.getByRole<HTMLButtonElement>("button", { name: "Créer une promotion" }).disabled).toBe(true);
});
