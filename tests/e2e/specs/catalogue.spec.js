import { expect, test } from "@playwright/test";
import { openProduct, screenshot, setup } from "./storefront.js";

test("SYS-01 · produit importé, variante, offre et image", async ({ page }, testInfo) => {
  const fixture = await setup(page);
  await openProduct(page, fixture);
  const main = page.getByRole("main");
  const price = new Intl.NumberFormat("fr-FR", {
    minimumFractionDigits: 2, maximumFractionDigits: 2,
  }).format(fixture.unitCents / 100);
  await expect(main.locator(".variant-offer .product-price")).toHaveText(`${price} EUR TTC`);
  await expect(main.locator(".variant-offer .offer-availability")).toHaveText("● Disponible");

  const image = main.getByRole("img", { name: `${fixture.productName} — image 1`, exact: true });
  await expect(image).toBeVisible();
  await expect.poll(() => image.evaluate((node) => node.currentSrc)).toBe(fixture.imageUrl);
  await expect.poll(() => image.evaluate((node) => node.complete && node.naturalWidth > 0)).toBe(true);
  await screenshot(page, testInfo, "SYS-01-fiche");
});
