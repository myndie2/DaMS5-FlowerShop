import { createLanguageSession, LANGUAGE_STORAGE_KEY } from "@flowershop/i18n";

export const storefrontLanguage = createLanguageSession({
  read: () => localStorage.getItem(LANGUAGE_STORAGE_KEY),
  write: (language) => localStorage.setItem(LANGUAGE_STORAGE_KEY, language),
});
