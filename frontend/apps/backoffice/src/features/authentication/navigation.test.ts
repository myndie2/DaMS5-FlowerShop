import { expect, it } from "vitest";
import { rememberReturnPath, restoreReturnPath, safeReturnPath } from "./navigation";
it.each([
  "https://evil.test/",
  "//evil.test/",
  "/\\evil.test/",
  "/backoffice/../outside",
  "/backoffice/auth/callback",
  null,
])("refuse une destination de retour non interne : %s", (value) => {
  expect(safeReturnPath(value, "https://eden.test", "/backoffice/")).toBe(
    "/backoffice/",
  );
});
it("conserve le chemin de l’écran demandé, y compris ses filtres", () => {
  expect(
    safeReturnPath(
      "/backoffice/promotions?page=2#edit",
      "https://eden.test",
      "/backoffice/",
    ),
  ).toBe("/backoffice/promotions?page=2#edit");
});

it("rétablit le lien profond après le callback et consomme seulement son chemin", () => {
  sessionStorage.clear();
  history.replaceState(null, "", "/backoffice/promotions?page=2#edit");
  rememberReturnPath("/backoffice/");
  history.replaceState(null, "", "/backoffice/auth/callback");
  restoreReturnPath("/backoffice/");
  expect(location.pathname + location.search + location.hash).toBe("/backoffice/promotions?page=2#edit");
  expect(sessionStorage.getItem("eden.backoffice.return-path")).toBeNull();
  history.replaceState(null, "", "/");
});
it("ne remplace pas une navigation ordinaire par un ancien chemin de retour", () => {
  history.replaceState(null, "", "/about");
  restoreReturnPath("/");
  expect(location.pathname).toBe("/about");
  history.replaceState(null, "", "/");
});
