import { createInstance } from "i18next";
import { availableLanguages, DEFAULT_LANGUAGE } from "./config";
import type { SupportedLanguage } from "./types";
import fr from "./locales/fr.json";
import en from "./locales/en.json";
import es from "./locales/es.json";
import it from "./locales/it.json";

export { I18nextProvider, useTranslation } from "react-i18next";
export { availableLanguages, DEFAULT_LANGUAGE } from "./config";
export type { SupportedLanguage } from "./types";

declare module "i18next" {
  interface CustomTypeOptions {
    resources: { translation: typeof fr };
  }
}

type Dictionary = { [K in keyof typeof fr]: { [P in keyof (typeof fr)[K]]: string } };
const dictionaries: Record<SupportedLanguage, Dictionary> = { fr, en, es, it };

export const LANGUAGE_STORAGE_KEY = "flowershop.language";

export function normalizeLanguage(value: unknown): SupportedLanguage {
  return availableLanguages.find(({ code }) => code === value)?.code ?? DEFAULT_LANGUAGE;
}

export async function createI18n(language?: unknown) {
  const instance = createInstance();
  const resources = Object.fromEntries(
    Object.entries(dictionaries).map(([code, translation]) => [
      code,
      { translation: structuredResources(translation) },
    ]),
  );
  await instance.init({
    lng: normalizeLanguage(language),
    supportedLngs: availableLanguages.map(({ code }) => code),
    fallbackLng: DEFAULT_LANGUAGE,
    resources,
    interpolation: { escapeValue: false },
  });
  return instance;
}

function structuredResources(dictionary: Dictionary) {
  return Object.fromEntries(
    Object.entries(dictionary).map(([section, strings]) => [section, { ...strings }]),
  );
}

export interface LanguageStorage {
  read(): string | null | Promise<string | null>;
  write(language: SupportedLanguage): void | Promise<void>;
}

/** One session per application. Storage failures leave the language usable in memory. */
export function createLanguageSession(storage: LanguageStorage) {
  let language: SupportedLanguage = DEFAULT_LANGUAGE;

  const ready = (async () => {
    try {
      language = normalizeLanguage(await storage.read());
    } catch {
      language = DEFAULT_LANGUAGE;
    }

    const instance = await createI18n(language);
    let pendingWrite = Promise.resolve();
    instance.on("languageChanged", (value) => {
      const selected = normalizeLanguage(value);
      language = selected;
      pendingWrite = pendingWrite.then(() => storage.write(selected)).catch(() => {});
    });
    return instance;
  })();

  return { ready, getLanguage: () => language };
}

export function changeLanguage(
  instance: Awaited<ReturnType<typeof createI18n>>,
  language: unknown,
) {
  return instance.changeLanguage(normalizeLanguage(language));
}
