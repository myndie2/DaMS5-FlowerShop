import { describe, expect, it } from "vitest";
import { availableLanguages, changeLanguage, createI18n } from "./index";

describe("i18n", () => {
  it("démarre en français par défaut ou avec une langue invalide", async () => {
    expect((await createI18n()).language).toBe("fr");
    expect((await createI18n("de")).language).toBe("fr");
  });

  it.each([
    ["fr", "Tableau de bord"],
    ["en", "Dashboard"],
    ["es", "Panel de control"],
    ["it", "Pannello di controllo"],
  ])("initialise %s avec un dictionnaire complet", async (code, dashboard) => {
    const i18n = await createI18n(code);
    expect(i18n.language).toBe(code);
    expect(i18n.t("backoffice.dashboard")).toBe(dashboard);
    const french = i18n.getResourceBundle("fr", "translation");
    for (const { code: language } of availableLanguages) {
      const bundle = i18n.getResourceBundle(language, "translation");
      expect(Object.keys(bundle).sort()).toEqual(Object.keys(french).sort());
      for (const section of Object.keys(french)) {
        expect(Object.keys(bundle[section]).sort()).toEqual(Object.keys(french[section]).sort());
        expect(Object.values(bundle[section]).every(
          (value) => typeof value === "string" && value.trim().length > 0,
        )).toBe(true);
      }
    }
  });

  it("change de langue et replie les traductions manquantes sur le français", async () => {
    const i18n = await createI18n();
    await changeLanguage(i18n, "en");
    expect(i18n.t("mobile.home")).toBe("Home");
    i18n.removeResourceBundle("en", "translation");
    expect(i18n.t("mobile.home")).toBe("Accueil");
    expect((await createI18n("en")).t("mobile.home")).toBe("Home");
    await changeLanguage(i18n, "de");
    expect(i18n.language).toBe("fr");
  });
});
