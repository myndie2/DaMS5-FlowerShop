import { readFile } from "node:fs/promises";
import { expect } from "@playwright/test";

function required(name) {
  const value = process.env[name];
  if (!value?.trim()) throw new Error(`Renseigner ${name}.`);
  return value;
}

function localUrl(value) {
  const url = new URL(value);
  if (!["http:", "https:"].includes(url.protocol)
    || !["localhost", "127.0.0.1", "[::1]"].includes(url.hostname)
    || url.username || url.password || url.hash || url.search) {
    throw new Error("Une URL HTTP(S) locale sans identifiants, query ou fragment est requise.");
  }
  return url;
}

export async function setup(page, authenticated = false) {
  const fixture = JSON.parse(await readFile(required("TSI_FIXTURE"), "utf8"));
  const { productName, sku, variantId, unitCents, imageUrl } = fixture;
  if (typeof productName !== "string" || !productName.trim()
    || typeof sku !== "string" || !sku.trim()
    || typeof variantId !== "string" || !/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(variantId)
    || !Number.isSafeInteger(unitCents) || unitCents <= 0 || unitCents > 1_000_000_000) {
    throw new Error("Renseigner productName, sku, variantId et unitCents EUR dans la fixture.");
  }
  const storefront = localUrl(required("TSI_STOREFRONT_URL"));
  const gateway = localUrl(required("TSI_GATEWAY_URL"));
  const image = authenticated ? null : localUrl(imageUrl);
  const keycloak = authenticated ? localUrl(required("TSI_KEYCLOAK_URL")) : null;
  const origins = new Set([storefront.origin, gateway.origin, image?.origin, keycloak?.origin]);
  await page.context().route("**/*", (route) => {
    const origin = new URL(route.request().url()).origin;
    return origins.has(origin) ? route.continue() : route.abort("blockedbyclient");
  });

  if (!authenticated) storefront.searchParams.set("view", "catalogue");
  await page.goto(storefront.href);
  if (keycloak) {
    await page.getByRole("button", { name: "Se connecter" }).click();
    await page.waitForURL((url) => url.origin === keycloak.origin
      && /\/(login-actions\/|protocol\/openid-connect\/auth)/.test(url.pathname));
    // Ces champs correspondent au thème Keycloak standard.
    await page.locator("#username").fill(required("TSI_LOGIN"));
    await page.locator("#password").fill(required("TSI_PASSWORD"));
    await page.locator("#kc-login").click();
    await page.waitForURL((url) => url.origin === storefront.origin);
    await expect(page.getByRole("button", { name: "Se déconnecter" })).toBeVisible();
  }

  return { ...fixture, imageUrl: image?.href };
}

export async function openProduct(page, fixture) {
  const main = page.getByRole("main");
  await page.getByRole("heading", { name: "Le catalogue EDEN.", exact: true }).waitFor();
  await main.getByRole("searchbox").fill(fixture.productName);
  await main.getByRole("link", { name: fixture.productName, exact: true }).click();
  await expect(main.getByRole("heading", { name: fixture.productName, exact: true })).toBeVisible();
  const variant = main.getByRole("combobox", { name: "Variante", exact: true });
  const option = variant.getByRole("option", { name: fixture.sku, exact: true });
  await expect(option).toHaveCount(1);
  await expect(option).toHaveAttribute("value", fixture.variantId);
  await variant.selectOption({ label: fixture.sku });
  await expect(variant).toHaveValue(fixture.variantId);
  await expect(main.getByText(`Réf. ${fixture.sku}`, { exact: true })).toBeVisible();
}

export async function screenshot(page, testInfo, name) {
  const path = testInfo.outputPath(`${name}.png`);
  await page.screenshot({ path, fullPage: true });
  await testInfo.attach(name, { path, contentType: "image/png" });
}
