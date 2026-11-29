import { expect, test } from "@playwright/test";
import { openProduct, screenshot, setup } from "./storefront.js";

const amount = (cents) => new Intl.NumberFormat("fr-FR", {
  style: "currency", currency: "EUR",
}).format(cents / 100);

function shopLink(page, name) {
  return page.getByRole("navigation", { name: "Navigation boutique" })
    .getByRole("link", { name, exact: true });
}

async function checkCart(page, fixture, quantity) {
  const line = page.getByRole("region", { name: "Articles du panier" }).getByRole("listitem");
  await expect(line).toHaveCount(1);
  await expect(line.getByText(`${amount(fixture.unitCents)} / unité`, { exact: true })).toBeVisible();
  await expect(line.locator(".cart-quantity span")).toHaveText(String(quantity));
  await expect(line.locator("strong")).toHaveText(amount(quantity * fixture.unitCents));
  await expect(page.locator(".cart-total strong")).toHaveText(amount(quantity * fixture.unitCents));
}

test("SYS-04 · ajout, mise à jour et relecture du panier", async ({ page }, testInfo) => {
  const fixture = await setup(page, true);
  // Le retour Keycloak ouvre le catalogue. Le compte de recette doit commencer vide.
  await shopLink(page, "Panier").click();
  const empty = page.getByText("Votre panier est vide.", { exact: true });
  await expect(empty).toBeVisible();
  await shopLink(page, "Catalogue").click();
  await openProduct(page, fixture);
  const productId = new URL(page.url()).searchParams.get("product");
  expect(productId).toBeTruthy();
  await test.step("Ajouter une unité et vérifier les montants", async () => {
    const [response] = await Promise.all([
      page.waitForResponse((response) => new URL(response.url()).pathname === "/api/v1/cart/carts/me/items"
        && response.request().method() === "POST"),
      page.getByRole("button", { name: "Ajouter au panier", exact: true }).click(),
    ]);
    expect(response.status()).toBe(200);
    const cart = await response.json();
    expect(cart.items).toHaveLength(1);
    expect(cart.items[0].variantId).toBe(fixture.variantId);
    await expect(page.getByText(/Article ajouté au panier\./)).toBeVisible();
    await page.getByRole("link", { name: /Voir mon panier/ }).click();
    await checkCart(page, fixture, 1);
  });
  await test.step("Augmenter à deux unités et relire via la navigation", async () => {
    await page.getByRole("button", { name: "Augmenter la quantité" }).click();
    await checkCart(page, fixture, 2);
    await shopLink(page, "Catalogue").click();
    await shopLink(page, "Panier").click();
    await checkCart(page, fixture, 2);
    const href = await page.getByRole("link", { name: "Voir cet article" }).getAttribute("href");
    expect(new URL(href, page.url()).searchParams.get("product")).toBe(productId);
    await screenshot(page, testInfo, "SYS-04-panier-relu");
  });
  await test.step("Retirer la ligne de recette", async () => {
    await page.getByRole("button", { name: "Retirer", exact: true }).click();
    await expect(empty).toBeVisible();
  });
});
